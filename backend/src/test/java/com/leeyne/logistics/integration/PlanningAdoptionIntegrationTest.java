package com.leeyne.logistics.integration;

import com.leeyne.logistics.entity.DispatchBatch;
import com.leeyne.logistics.mapper.OperationLogMapper;
import com.leeyne.logistics.service.PlanningJobClaimService;
import com.leeyne.logistics.service.PlanningJobProcessor;
import com.leeyne.logistics.service.PlanningJobService;
import com.leeyne.logistics.service.DispatchSimulationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;

class PlanningAdoptionIntegrationTest extends MySqlIntegrationSupport {
    @Autowired PlanningJobClaimService claims;
    @Autowired PlanningJobProcessor processor;
    @Autowired PlanningJobService planning;
    @Autowired DispatchSimulationService simulation;
    @MockitoSpyBean OperationLogMapper operationLogs;

    private long warehouse;
    private long store;
    private long vehicle;
    private long driver;
    private long task;
    private final OffsetDateTime departure = OffsetDateTime.now(ZoneOffset.ofHours(8))
            .plusDays(1).withHour(8).withMinute(0).withSecond(0).withNano(0);

    @BeforeEach
    void prepareInputs() throws Exception {
        warehouse = warehouseId();
        jdbc.update("UPDATE warehouses SET enabled=1 WHERE id=?", warehouse);
        store = data(send(HttpMethod.POST, "/stores", Map.of("name", "Adoption shop", "address", "Shop address",
                "longitude", 119.3, "latitude", 26.0), 201)).path("id").asLong();
        vehicle = data(send(HttpMethod.POST, "/vehicles", Map.of("plateNumber", "ADOPT001",
                "warehouseId", warehouse, "capacityWeightKg", 1000, "capacityVolumeM3", 10), 201)).path("id").asLong();
        driver = user("adoption_driver", "13800000001", "driver", warehouse).path("id").asLong();
        task = createReadyTask(100);
    }

    @Test
    void adoptsOnceAndPreservesBatchAfterPlanningRecordsAreDeleted() throws Exception {
        long job = process("first", List.of(task));
        var first = data(send(HttpMethod.POST, adoptPath(job), null, 200));
        long batch = first.path("batchId").asLong();
        assertTrue(batch > 0);
        assertEquals("pending_departure", first.path("status").asText());
        var adopted = OffsetDateTime.parse(first.path("adoptedAt").asText());
        String expectedNo = departure.toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE)
                + String.format(Locale.ROOT, "%04d%02d%02d", OPERATOR_ID, 1, 1)
                + adopted.withOffsetSameInstant(ZoneOffset.ofHours(8)).format(DateTimeFormatter.ofPattern("MMddHHmmss"));
        assertEquals(expectedNo, first.path("batchNo").asText());
        assertEquals(batch, data(send(HttpMethod.POST, adoptPath(job), null, 200)).path("batchId").asLong());
        assertCounts(1, 1, 1, 1);
        var assigned = jdbc.queryForMap("SELECT status,batch_id,route_id,version FROM delivery_tasks WHERE id=?", task);
        assertEquals("assigned", assigned.get("status"));
        assertEquals(batch, ((Number) assigned.get("batch_id")).longValue());
        assertEquals(3, ((Number) assigned.get("version")).intValue());
        long route = ((Number) assigned.get("route_id")).longValue();
        var metrics = jdbc.queryForMap("SELECT distance_m,travel_seconds,waiting_seconds,service_seconds FROM routes WHERE id=?", route);
        assertEquals(2000, ((Number) metrics.get("distance_m")).longValue());
        assertEquals(1200, ((Number) metrics.get("travel_seconds")).longValue());
        assertEquals(3000, ((Number) metrics.get("waiting_seconds")).longValue());
        assertEquals(900, ((Number) metrics.get("service_seconds")).longValue());
        assertEquals(batch, jdbc.queryForObject("SELECT adopted_batch_id FROM planning_job_results WHERE job_id=?", Long.class, job));

        jdbc.update("DELETE FROM planning_job_results WHERE job_id=?", job);
        jdbc.update("DELETE FROM planning_jobs WHERE id=?", job);
        assertCounts(1, 1, 1, 1);
        var map = JSON.readTree(jdbc.queryForObject("SELECT map_snapshot FROM routes WHERE id=?", String.class, route));
        assertEquals(3, map.path("stops").size());
        var resource = JSON.readTree(jdbc.queryForObject("SELECT resource_snapshot FROM routes WHERE id=?", String.class, route));
        assertEquals("ADOPT001", resource.path("vehicle").path("plateNumber").asText());
        var savedTask = JSON.readTree(jdbc.queryForObject("SELECT task_snapshot FROM route_stops WHERE route_id=?", String.class, route));
        assertFalse(savedTask.path("displayCode").asText().isBlank());
    }

    @Test
    void partialAdoptionLeavesOversizedTaskReady() throws Exception {
        long oversized = createReadyTask(1001);
        long job = process("partial", List.of(task, oversized));
        send(HttpMethod.POST, adoptPath(job), null, 200);
        assertCounts(1, 1, 1, 1);
        assertEquals("ready", jdbc.queryForObject("SELECT status FROM delivery_tasks WHERE id=?", String.class, oversized));
        assertNull(jdbc.queryForObject("SELECT batch_id FROM delivery_tasks WHERE id=?", Long.class, oversized));
    }

    @Test
    void rejectsChangedTaskWithoutCreatingBatch() throws Exception {
        long job = process("changed", List.of(task));
        jdbc.update("UPDATE delivery_tasks SET version=version+1 WHERE id=?", task);
        error(HttpMethod.POST, adoptPath(job), null, 409, "DATA_VERSION_CONFLICT");
        assertCounts(0, 0, 0, 0);
    }

    @Test
    void alsoRejectsChangesToAnUnassignedTask() throws Exception {
        long oversized = createReadyTask(1001);
        long job = process("unassigned-changed", List.of(task, oversized));
        jdbc.update("UPDATE delivery_tasks SET version=version+1 WHERE id=?", oversized);
        error(HttpMethod.POST, adoptPath(job), null, 409, "DATA_VERSION_CONFLICT");
        assertCounts(0, 0, 0, 0);
    }

    @Test
    void disabledDriverPreventsAdoption() throws Exception {
        long job = process("disabled-driver", List.of(task));
        jdbc.update("UPDATE users SET enabled=0,version=version+1 WHERE id=?", driver);
        error(HttpMethod.POST, adoptPath(job), null, 409, "PLANNING_DRIVER_UNAVAILABLE");
        assertCounts(0, 0, 0, 0);
    }

    @Test
    void rejectsCrossWarehouseAndDriverRoles() throws Exception {
        long job = process("permissions", List.of(task));
        long other = warehouse("Other", "Other address").path("id").asLong();
        user("other_dispatcher", "13800000002", "dispatcher", other);
        call(login("other_dispatcher", "123456"), HttpMethod.POST, adoptPath(job), null, 403);
        call(login("adoption_driver", "123456"), HttpMethod.POST, adoptPath(job), null, 403);
        assertCounts(0, 0, 0, 0);
    }

    @Test
    void rejectsOverlappingVehicleAndDriverAssignment() throws Exception {
        long secondTask = createReadyTask(100);
        long firstJob = process("overlap-first", List.of(task));
        long secondJob = process("overlap-second", List.of(secondTask));
        send(HttpMethod.POST, adoptPath(firstJob), null, 200);
        error(HttpMethod.POST, adoptPath(secondJob), null, 409, "PLANNING_RESOURCE_TIME_CONFLICT");
        assertCounts(1, 1, 1, 1);
        assertEquals("ready", jdbc.queryForObject("SELECT status FROM delivery_tasks WHERE id=?", String.class, secondTask));
    }

    @Test
    void logWriteFailureRollsBackAllAdoptionWrites() throws Exception {
        long job = process("rollback", List.of(task));
        doReturn(0).when(operationLogs).insertBatchAdopt(anyLong(), any(DispatchBatch.class));
        assertThrows(jakarta.servlet.ServletException.class, () -> send(HttpMethod.POST, adoptPath(job), null, 200));
        assertCounts(0, 0, 0, 0);
        assertEquals("ready", jdbc.queryForObject("SELECT status FROM delivery_tasks WHERE id=?", String.class, task));
        assertEquals(2, jdbc.queryForObject("SELECT version FROM delivery_tasks WHERE id=?", Integer.class, task));
        assertNull(jdbc.queryForObject("SELECT batch_id FROM delivery_tasks WHERE id=?", Long.class, task));
        assertNull(jdbc.queryForObject("SELECT adopted_batch_id FROM planning_job_results WHERE job_id=?", Long.class, job));
    }

    @Test
    void refusesEmptyAndCorruptedCandidateResults() throws Exception {
        long oversized = createReadyTask(1001);
        long emptyJob = process("empty", List.of(oversized));
        error(HttpMethod.POST, adoptPath(emptyJob), null, 409, "PLANNING_NO_ROUTES_TO_ADOPT");
        long job = process("corrupt", List.of(task));
        jdbc.update("UPDATE planning_job_results SET result_snapshot=JSON_SET(result_snapshot,'$.routes[0].distanceMeters',1) WHERE job_id=?", job);
        error(HttpMethod.POST, adoptPath(job), null, 409, "PLANNING_RESULT_INVALID");
        assertCounts(0, 0, 0, 0);
    }

    @Test
    void concurrentAdoptionReturnsOneBatch() throws Exception {
        long job = process("concurrent", List.of(task));
        var authentication = asOperator(() -> SecurityContextHolder.getContext().getAuthentication());
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Long> adopt = () -> {
                assertTrue(start.await(10, TimeUnit.SECONDS));
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
                try { return planning.adopt(job).batchId(); }
                finally { SecurityContextHolder.clearContext(); }
            };
            var first = executor.submit(adopt);
            var second = executor.submit(adopt);
            start.countDown();
            assertEquals(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        }
        assertCounts(1, 1, 1, 1);
    }

    @Test
    void simulationCompletesBatchCreatedByRealAdoptionFlow() throws Exception {
        long job = process("simulate-adoption", List.of(task));
        long batch = data(send(HttpMethod.POST, adoptPath(job), null, 200)).path("batchId").asLong();
        send(HttpMethod.DELETE, "/planning-jobs/" + job, null, 204);
        simulation.advanceBatch(batch, departure.withOffsetSameInstant(ZoneOffset.UTC).plusHours(4).toLocalDateTime());
        assertEquals("completed", jdbc.queryForObject("SELECT status FROM dispatch_batches WHERE id=?", String.class, batch));
        assertEquals("completed", jdbc.queryForObject("SELECT status FROM delivery_tasks WHERE id=?", String.class, task));
        assertEquals(5, jdbc.queryForObject("SELECT version FROM delivery_tasks WHERE id=?", Integer.class, task));
        assertEquals(5, jdbc.queryForObject("SELECT COUNT(*) FROM operation_logs WHERE event_key IS NOT NULL", Integer.class));
    }

    private long createReadyTask(int weight) throws Exception {
        long id = data(send(HttpMethod.POST, "/tasks", Map.of("warehouseId", warehouse, "storeId", store,
                "businessDate", departure.toLocalDate().toString(), "weightKg", weight, "volumeM3", 1,
                "receiveWindowStart", "09:00:00", "receiveWindowEnd", "12:00:00", "serviceDurationSeconds", 900), 201))
                .path("id").asLong();
        send(HttpMethod.PATCH, "/tasks/" + id + "/ready", Map.of("version", 1), 200);
        return id;
    }

    private long process(String key, List<Long> tasks) throws Exception {
        long id = data(send(HttpMethod.POST, "/planning-jobs", Map.of("requestKey", key, "taskIds", tasks,
                "plannedDepartureAt", departure.toString(), "vehicles", List.of(Map.of("vehicleId", vehicle,
                        "driverId", driver, "latestReturnAt", departure.plusHours(4).toString()))), 202))
                .path("jobId").asLong();
        processor.process(claims.claimNext().orElseThrow());
        assertEquals("succeeded", jdbc.queryForObject("SELECT status FROM planning_jobs WHERE id=?", String.class, id));
        return id;
    }

    private static String adoptPath(long id) { return "/planning-jobs/" + id + "/adopt"; }

    private void assertCounts(int batches, int routes, int stops, int logs) {
        assertEquals(batches, jdbc.queryForObject("SELECT COUNT(*) FROM dispatch_batches", Integer.class));
        assertEquals(routes, jdbc.queryForObject("SELECT COUNT(*) FROM routes", Integer.class));
        assertEquals(stops, jdbc.queryForObject("SELECT COUNT(*) FROM route_stops", Integer.class));
        assertEquals(logs, jdbc.queryForObject("SELECT COUNT(*) FROM operation_logs WHERE action='planning_adopt'", Integer.class));
    }
}
