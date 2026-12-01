package com.leeyne.logistics.integration;

import com.leeyne.logistics.entity.PlanningJob;
import com.leeyne.logistics.mapper.OperationLogMapper;
import com.leeyne.logistics.mapper.PlanningJobMapper;
import com.leeyne.logistics.service.PlanningJobClaimService;
import com.leeyne.logistics.service.PlanningJobProcessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;

class PlanningJobDeletionIntegrationTest extends MySqlIntegrationSupport {
    @Autowired PlanningJobClaimService claims;
    @Autowired PlanningJobProcessor processor;
    @MockitoSpyBean PlanningJobMapper jobs;
    @MockitoSpyBean OperationLogMapper logs;

    private long warehouse;
    private long task;
    private long job;

    @BeforeEach
    void prepareQueuedJob() throws Exception {
        warehouse = warehouseId();
        jdbc.update("UPDATE warehouses SET enabled=1 WHERE id=?", warehouse);
        long store = data(send(HttpMethod.POST, "/stores", Map.of("name", "Deletion shop", "address", "Deletion address",
                "longitude", 119.3, "latitude", 26.0), 201)).path("id").asLong();
        var departure = OffsetDateTime.now(ZoneOffset.ofHours(8)).plusDays(1)
                .withHour(8).withMinute(0).withSecond(0).withNano(0);
        task = data(send(HttpMethod.POST, "/tasks", Map.of("warehouseId", warehouse, "storeId", store,
                "businessDate", departure.toLocalDate().toString(), "weightKg", 100, "volumeM3", 1,
                "receiveWindowStart", "09:00:00", "receiveWindowEnd", "12:00:00", "serviceDurationSeconds", 900), 201))
                .path("id").asLong();
        send(HttpMethod.PATCH, "/tasks/" + task + "/ready", Map.of("version", 1), 200);
        long vehicle = data(send(HttpMethod.POST, "/vehicles", Map.of("plateNumber", "DELETE001", "warehouseId", warehouse,
                "capacityWeightKg", 1000, "capacityVolumeM3", 10), 201)).path("id").asLong();
        long driver = user("delete_driver", "13800000001", "driver", warehouse).path("id").asLong();
        job = data(send(HttpMethod.POST, "/planning-jobs", Map.of("requestKey", "delete-test", "taskIds", List.of(task),
                "plannedDepartureAt", departure.toString(), "vehicles", List.of(Map.of("vehicleId", vehicle,
                        "driverId", driver, "latestReturnAt", departure.plusHours(4).toString()))), 202)).path("jobId").asLong();
    }

    @Test
    void deletesQueuedJobAndRetainsTaskPlanningHistory() throws Exception {
        assertEquals("", send(HttpMethod.DELETE, path(), null, 204).getResponse().getContentAsString());
        assertDeleted();
        assertTrue(claims.claimNext().isEmpty());
        assertEquals("ready", jdbc.queryForObject("SELECT status FROM delivery_tasks WHERE id=?", String.class, task));
        assertEquals(1, jdbc.queryForObject("SELECT planning_submitted FROM delivery_tasks WHERE id=?", Integer.class, task));
        assertEquals(2, jdbc.queryForObject("SELECT version FROM delivery_tasks WHERE id=?", Integer.class, task));
        var details = JSON.readTree(jdbc.queryForObject(
                "SELECT details FROM operation_logs WHERE action='planning_job_delete' AND entity_id=?", String.class, job));
        assertEquals("queued", details.path("status").asText());
        assertEquals(OPERATOR_ID, jdbc.queryForObject(
                "SELECT actor_id FROM operation_logs WHERE action='planning_job_delete' AND entity_id=?", Long.class, job));
        error(HttpMethod.DELETE, path(), null, 404, "PLANNING_JOB_NOT_FOUND");
    }

    @Test
    void deletesSucceededJobIncludingPersistedMapAndResult() throws Exception {
        processor.process(claims.claimNext().orElseThrow());
        jobs.saveMapSnapshotIfAbsent(job, "{\"source\":\"fixed_test\",\"routes\":[]}");
        send(HttpMethod.DELETE, path(), null, 204);
        assertDeleted();
        error(HttpMethod.GET, path() + "/result", null, 404, "PLANNING_JOB_NOT_FOUND");
        error(HttpMethod.GET, path() + "/map-data", null, 404, "PLANNING_JOB_NOT_FOUND");
    }

    @Test
    void deletesFailedJobWithNoResult() throws Exception {
        var claim = claims.claimNext().orElseThrow();
        assertEquals(1, jobs.markFailed(job, claim.executionToken(), "PROCESSING_FAILED", null));
        send(HttpMethod.DELETE, path(), null, 204);
        assertDeleted();
    }

    @Test
    void workerWithAlreadyReadInputCannotRecreateDeletedResult() throws Exception {
        var claim = claims.claimNext().orElseThrow();
        PlanningJob capturedJob = jobs.findActiveExecution(job, claim.executionToken());
        CountDownLatch inputRead = new CountDownLatch(1);
        CountDownLatch continueProcessing = new CountDownLatch(1);
        doAnswer(invocation -> {
            inputRead.countDown();
            assertTrue(continueProcessing.await(15, TimeUnit.SECONDS));
            return capturedJob;
        }).when(jobs).findActiveExecution(job, claim.executionToken());

        try (var executor = Executors.newSingleThreadExecutor()) {
            var worker = executor.submit(() -> processor.process(claim));
            try {
                assertTrue(inputRead.await(10, TimeUnit.SECONDS));
                send(HttpMethod.DELETE, path(), null, 204);
            } finally {
                continueProcessing.countDown();
            }
            worker.get(20, TimeUnit.SECONDS);
        }
        assertDeleted();
    }

    @Test
    void auditFailureRollsBackBothDeletes() throws Exception {
        processor.process(claims.claimNext().orElseThrow());
        String original = jobs.findResultSnapshot(job);
        doReturn(0).when(logs).insertPlanningJobDelete(anyLong(), any(PlanningJob.class));
        var failure = assertThrows(jakarta.servlet.ServletException.class,
                () -> send(HttpMethod.DELETE, path(), null, 204));
        assertEquals("Planning job deletion log insert failed", failure.getCause().getMessage());
        assertEquals("succeeded", jdbc.queryForObject("SELECT status FROM planning_jobs WHERE id=?", String.class, job));
        assertEquals(original, jobs.findResultSnapshot(job));
        assertEquals(0, deletionLogCount());
    }

    @Test
    void zeroDeletedJobRowsRollBackResultDeletion() throws Exception {
        processor.process(claims.claimNext().orElseThrow());
        String original = jobs.findResultSnapshot(job);
        doReturn(0).when(jobs).deleteById(job);
        var failure = assertThrows(jakarta.servlet.ServletException.class,
                () -> send(HttpMethod.DELETE, path(), null, 204));
        assertEquals("Planning job delete failed", failure.getCause().getMessage());
        assertNotNull(jobs.findJobById(job));
        assertEquals(original, jobs.findResultSnapshot(job));
        assertEquals(0, deletionLogCount());
    }

    @Test
    void checksRoleWarehouseAndInvalidIds() throws Exception {
        long other = warehouse("Other deletion warehouse", "Other deletion address").path("id").asLong();
        user("other_delete_dispatcher", "13800000002", "dispatcher", other);
        call(login("other_delete_dispatcher", "123456"), HttpMethod.DELETE, path(), null, 403);
        call(login("delete_driver", "123456"), HttpMethod.DELETE, path(), null, 403);
        ApiClient anonymous = new ApiClient();
        refreshCsrf(anonymous);
        call(anonymous, HttpMethod.DELETE, path(), null, 401);
        assertNotNull(jobs.findJobById(job));
        error(HttpMethod.DELETE, "/planning-jobs/0", null, 400, "INVALID_ARGUMENT");
        user("own_delete_dispatcher", "13800000003", "dispatcher", warehouse);
        call(login("own_delete_dispatcher", "123456"), HttpMethod.DELETE, path(), null, 204);
        assertDeleted();
    }

    private String path() { return "/planning-jobs/" + job; }

    private int deletionLogCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM operation_logs WHERE action='planning_job_delete' AND entity_id=?",
                Integer.class, job);
    }

    private void assertDeleted() {
        assertNull(jobs.findJobById(job));
        assertNull(jobs.findResultSnapshot(job));
        assertEquals(1, deletionLogCount());
    }
}
