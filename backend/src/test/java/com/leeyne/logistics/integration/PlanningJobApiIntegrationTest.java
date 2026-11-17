package com.leeyne.logistics.integration;

import com.leeyne.logistics.mapper.PlanningJobMapper;
import com.leeyne.logistics.mapper.TaskMapper;
import com.leeyne.logistics.service.PlanningJobClaimService;
import com.leeyne.logistics.service.PlanningJobProcessor;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PlanningJobApiIntegrationTest extends MySqlIntegrationSupport {
    private static final String PATH = "/planning-jobs";
    @MockitoSpyBean TaskMapper taskMapper;

    private long warehouse;
    private long task;
    private long vehicle;
    private long driver;
    private final OffsetDateTime departure = OffsetDateTime.now(ZoneOffset.ofHours(8))
            .plusDays(1).withHour(8).withMinute(0).withSecond(0).withNano(0);

    @BeforeEach
    void preparePlanningInputs() throws Exception {
        warehouse = warehouseId();
        jdbc.update("UPDATE warehouses SET enabled=1 WHERE id=?", warehouse);
        long store = data(send(HttpMethod.POST, "/stores", Map.of(
                "name", "Shop", "address", "Shop address", "longitude", 119.3, "latitude", 26.0), 201))
                .path("id").asLong();
        task = data(send(HttpMethod.POST, "/tasks", Map.of(
                "warehouseId", warehouse, "storeId", store, "businessDate", departure.toLocalDate().toString(),
                "weightKg", 100, "volumeM3", 1, "receiveWindowStart", "09:00:00",
                "receiveWindowEnd", "12:00:00", "serviceDurationSeconds", 900), 201)).path("id").asLong();
        send(HttpMethod.PATCH, "/tasks/" + task + "/ready", Map.of("version", 1), 200);
        vehicle = data(send(HttpMethod.POST, "/vehicles", Map.of(
                "plateNumber", "TEST001", "warehouseId", warehouse,
                "capacityWeightKg", 1000, "capacityVolumeM3", 10), 201)).path("id").asLong();
        driver = user("planning_driver", "13800000001", "driver", warehouse).path("id").asLong();
    }

    @Test
    void submitCreatesQueuedJobAndRetryReturnsSameId() throws Exception {
        var first = data(send(HttpMethod.POST, PATH, body(4), 202));
        long jobId = first.path("jobId").asLong();
        assertTrue(jobId > 0);
        assertEquals("queued", first.path("status").asText());
        assertDoesNotThrow(() -> OffsetDateTime.parse(first.path("createdAt").asText()));
        assertEquals("ready", jdbc.queryForObject("SELECT status FROM delivery_tasks WHERE id=?", String.class, task));
        assertEquals(2, jdbc.queryForObject("SELECT version FROM delivery_tasks WHERE id=?", Integer.class, task));
        assertEquals(1, planningFlag());
        var snapshot = JSON.readTree(jdbc.queryForObject(
                "SELECT input_snapshot FROM planning_jobs WHERE id=?", String.class, jobId));
        assertEquals(task, snapshot.path("tasks").get(0).path("id").asLong());
        var pair = snapshot.path("capacity").get(0);
        assertEquals(vehicle, pair.path("vehicleId").asLong());
        assertEquals(driver, pair.path("driverId").asLong());

        assertEquals(jobId, data(send(HttpMethod.POST, PATH, body(4), 202)).path("jobId").asLong());
        error(HttpMethod.POST, PATH, body(5), 409, "PLANNING_REQUEST_KEY_CONFLICT");
        assertEquals(1, jobCount());
    }

    @Test
    void unavailableVehicleAndCrossWarehouseSubmissionDoNotWrite() throws Exception {
        long other = warehouse("Other warehouse", "Other address").path("id").asLong();
        user("other_dispatcher", "13800000002", "dispatcher", other);
        call(login("other_dispatcher", "123456"), HttpMethod.POST, PATH, body(4), 403);

        jdbc.update("UPDATE vehicles SET enabled=0 WHERE id=?", vehicle);
        error(HttpMethod.POST, PATH, body(4), 409, "PLANNING_VEHICLE_UNAVAILABLE");
        assertEquals(0, jobCount());
        assertEquals(0, planningFlag());
    }

    @Test
    void taskMarkFailureRollsBackJobInsert() {
        doThrow(new IllegalStateException("simulated task mark failure"))
                .when(taskMapper).markPlanningSubmitted(List.of(task));
        var failure = assertThrows(jakarta.servlet.ServletException.class,
                () -> send(HttpMethod.POST, PATH, body(4), 202));
        assertEquals("simulated task mark failure", failure.getCause().getMessage());
        assertEquals(0, jobCount());
        assertEquals(0, planningFlag());
    }

    @Autowired PlanningJobClaimService claimService;
    @Autowired PlanningJobMapper planningJobMapper;

    @Test
    void expiredJobCanBeReclaimedAndOnlyCurrentOwnerCanFinish() throws Exception {
        long jobId = data(send(HttpMethod.POST, PATH, body(4), 202)).path("jobId").asLong();

        var first = claimService.claimNext().orElseThrow();
        assertEquals(jobId, first.jobId());
        assertEquals("running", jobStatus(jobId));
        assertTrue(claimService.claimNext().isEmpty());

        jdbc.update("""
                update planning_jobs
                set lease_expires_at = timestampadd(second, -1, utc_timestamp(6))
                where id = ?
                """, jobId);
        assertEquals(0, planningJobMapper.markFailed(
                jobId, first.executionToken(), "TEST_FAILURE", "Expired attempt"));

        var second = claimService.claimNext().orElseThrow();
        assertEquals(jobId, second.jobId());
        assertNotEquals(first.executionToken(), second.executionToken());
        assertEquals(0, planningJobMapper.markFailed(
                jobId, first.executionToken(), "TEST_FAILURE", "Old attempt"));
        assertEquals("running", jobStatus(jobId));

        assertEquals(1, planningJobMapper.markFailed(
                jobId, second.executionToken(), "TEST_FAILURE", "Current attempt"));
        assertEquals("failed", jobStatus(jobId));
        assertTrue(claimService.claimNext().isEmpty());
    }

    private String jobStatus(long jobId) {
        return jdbc.queryForObject("select status from planning_jobs where id = ?", String.class, jobId);
    }

    @Autowired PlanningJobProcessor processor;

    @Test
    void fixedMatrixProcessingPersistsResultAndLeavesTasksUnassigned() throws Exception {
        long jobId = data(send(HttpMethod.POST, PATH, body(4), 202)).path("jobId").asLong();
        String resultPath = PATH + "/" + jobId + "/result";
        error(HttpMethod.GET, resultPath, null, 409, "PLANNING_RESULT_NOT_READY");
        var claim = claimService.claimNext().orElseThrow();
        processor.process(claim);
        processor.process(claim);

        assertEquals("succeeded", jobStatus(jobId));
        var matrix = JSON.readTree(jdbc.queryForObject(
                "select matrix_snapshot from planning_jobs where id=?", String.class, jobId));
        assertEquals("fixed_test", matrix.path("source").asText());
        var result = JSON.readTree(jdbc.queryForObject(
                "select result_snapshot from planning_job_results where job_id=?", String.class, jobId));
        var response = data(send(HttpMethod.GET, resultPath, null, 200));
        assertEquals(result.path("source"), response.path("source"));
        assertEquals(result.path("routes").size(), response.path("routes").size());
        assertEquals(task, response.path("routes").get(0).path("stops").get(0).path("taskId").asLong());
        assertEquals(result.path("unassignedTaskIds"), response.path("unassignedTaskIds"));
        assertTrue(response.path("unassignedTasks").isArray());
        assertTrue(response.path("unassignedTasks").isEmpty());
        var route = result.path("routes").get(0);
        assertEquals(2000, route.path("distanceMeters").asInt());
        assertEquals(task, route.path("stops").get(0).path("taskId").asLong());
        assertEquals(0, result.path("unassignedTaskIds").size());
        assertEquals("ready", jdbc.queryForObject(
                "select status from delivery_tasks where id=?", String.class, task));
    }

    @Test
    void partialPlanSucceedsAndReturnsRoutesAlongsideUnassignedTasks() throws Exception {
        long storeId = jdbc.queryForObject("SELECT store_id FROM delivery_tasks WHERE id=?", Long.class, task);
        long oversizedTask = data(send(HttpMethod.POST, "/tasks", Map.of(
                "warehouseId", warehouse, "storeId", storeId, "businessDate", departure.toLocalDate().toString(),
                "weightKg", 1001, "volumeM3", 1, "receiveWindowStart", "09:00:00",
                "receiveWindowEnd", "12:00:00", "serviceDurationSeconds", 900), 201)).path("id").asLong();
        send(HttpMethod.PATCH, "/tasks/" + oversizedTask + "/ready", Map.of("version", 1), 200);

        long jobId = data(send(HttpMethod.POST, PATH, body(4, List.of(task, oversizedTask)), 202))
                .path("jobId").asLong();
        processor.process(claimService.claimNext().orElseThrow());

        assertEquals("succeeded", jobStatus(jobId));
        var result = data(send(HttpMethod.GET, PATH + "/" + jobId + "/result", null, 200));
        assertEquals(1, result.path("routes").size());
        var stops = result.path("routes").get(0).path("stops");
        assertEquals(1, stops.size());
        assertEquals(task, stops.get(0).path("taskId").asLong());
        assertEquals(1, result.path("unassignedTaskIds").size());
        assertEquals(oversizedTask, result.path("unassignedTaskIds").get(0).asLong());
        assertEquals(1, result.path("unassignedTasks").size());
        assertEquals(oversizedTask, result.path("unassignedTasks").get(0).path("id").asLong());
        assertEquals("Exceeds the weight or volume capacity of every selected vehicle",
                result.path("unassignedReasons").path(Long.toString(oversizedTask)).asText());
        String driverName = jdbc.queryForObject("SELECT name FROM users WHERE id=?", String.class, driver);
        assertEquals(driverName, result.path("routes").get(0).path("driverName").asText());
        assertEquals("TEST001", result.path("routes").get(0).path("vehiclePlateNumber").asText());
        String taskCode = data(send(HttpMethod.GET, "/tasks/" + task, null, 200)).path("displayCode").asText();
        assertFalse(taskCode.isBlank());
        assertEquals(taskCode, stops.get(0).path("taskDisplayCode").asText());
    }

    @Test
    void missedReceivingWindowIsExplainedFromTheSavedPlanningInput() throws Exception {
        jdbc.update("""
                UPDATE delivery_tasks SET receive_window_start=?, receive_window_end=?, service_duration_seconds=60
                WHERE id=?
                """, departure.plusMinutes(1).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime(),
                departure.plusMinutes(5).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime(), task);
        long jobId = data(send(HttpMethod.POST, PATH, body(4), 202)).path("jobId").asLong();
        processor.process(claimService.claimNext().orElseThrow());

        assertEquals("succeeded", jobStatus(jobId));
        var result = data(send(HttpMethod.GET, PATH + "/" + jobId + "/result", null, 200));
        assertTrue(result.path("routes").isEmpty());
        assertEquals("Direct travel at the planned departure would finish service after the receiving window",
                result.path("unassignedReasons").path(Long.toString(task)).asText());
    }

    @Test
    void returnDeadlineIsExplainedFromTheSavedPlanningInput() throws Exception {
        var request = new java.util.HashMap<>(body(4));
        request.put("vehicles", List.of(Map.of("vehicleId", vehicle, "driverId", driver,
                "latestReturnAt", departure.plusMinutes(15).toString())));
        long jobId = data(send(HttpMethod.POST, PATH, request, 202)).path("jobId").asLong();
        processor.process(claimService.claimNext().orElseThrow());

        assertEquals("succeeded", jobStatus(jobId));
        var result = data(send(HttpMethod.GET, PATH + "/" + jobId + "/result", null, 200));
        assertTrue(result.path("routes").isEmpty());
        assertEquals("Direct delivery and return would exceed every eligible vehicle's return deadline",
                result.path("unassignedReasons").path(Long.toString(task)).asText());
    }

    @Test
    void onlyAuthorizedWarehouseRolesCanReadPlanningResults() throws Exception {
        long jobId = data(send(HttpMethod.POST, PATH, body(4), 202)).path("jobId").asLong();
        processor.process(claimService.claimNext().orElseThrow());
        String resultPath = PATH + "/" + jobId + "/result";
        assertEquals("succeeded", jobStatus(jobId));

        long otherWarehouse = warehouse("Other warehouse", "Other address").path("id").asLong();
        user("own_dispatcher", "13800000002", "dispatcher", warehouse);
        user("other_dispatcher", "13800000003", "dispatcher", otherWarehouse);
        var ownDispatcher = login("own_dispatcher", "123456");
        call(ownDispatcher, HttpMethod.GET, resultPath, null, 200);
        var jobs = data(call(ownDispatcher, HttpMethod.GET, PATH, null, 200));
        assertEquals(1, jobs.path("total").asInt());
        var listedJob = jobs.path("records").get(0);
        assertEquals(jobId, listedJob.path("jobId").asLong());
        assertEquals("Warehouse", listedJob.path("warehouseName").asText());
        assertEquals("Fixture Operator", listedJob.path("requestedByName").asText());
        call(login("other_dispatcher", "123456"), HttpMethod.GET, resultPath, null, 403);
        call(login("planning_driver", "123456"), HttpMethod.GET, resultPath, null, 403);
        error(HttpMethod.GET, PATH + "/" + Long.MAX_VALUE + "/result", null, 404, "PLANNING_JOB_NOT_FOUND");
    }

    @Test
    void processorRejectsOldClaimAndRecordsProcessingFailure() throws Exception {
        long jobId = data(send(HttpMethod.POST, PATH, body(4), 202)).path("jobId").asLong();
        var first = claimService.claimNext().orElseThrow();
        jdbc.update("update planning_jobs set lease_expires_at=utc_timestamp(6) where id=?", jobId);
        var second = claimService.claimNext().orElseThrow();
        processor.process(first);
        assertEquals("running", jobStatus(jobId));

        jdbc.update("update planning_jobs set input_snapshot=json_object() where id=?", jobId);
        processor.process(second);
        assertEquals("failed", jobStatus(jobId));
        assertEquals(0, jdbc.queryForObject("select count(*) from planning_job_results", Integer.class));

        var english = data(send(HttpMethod.GET, PATH, null, 200)).path("records").get(0);
        var chinese = data(mvc.perform(authenticated(get(PREFIX + PATH).contextPath(PREFIX))
                .header("Accept-Language", "zh-CN"))
                .andExpect(status().isOk()).andReturn()).path("records").get(0);
        assertEquals(jobId, english.path("jobId").asLong());
        assertEquals(jobId, chinese.path("jobId").asLong());
        assertEquals("failed", english.path("status").asText());
        assertEquals("failed", chinese.path("status").asText());
        assertEquals("Planning failed. Please submit the job again.", english.path("errorMessage").asText());
        assertEquals("规划处理失败，请重新提交", chinese.path("errorMessage").asText());

        var details = data(send(HttpMethod.GET, PATH + "/" + jobId + "/result", null, 200));
        assertEquals("failed", details.path("status").asText());
        assertEquals("The planning input could not be read.", details.path("errorMessage").asText());
        assertTrue(details.path("routes").isEmpty());
        assertTrue(details.path("unassignedTaskIds").isEmpty());
    }

    @Test
    void failedJobShowsSelectedTasksEvenBeforeDetailedReasonsWereRecorded() throws Exception {
        long jobId = data(send(HttpMethod.POST, PATH, body(4), 202)).path("jobId").asLong();
        var claim = claimService.claimNext().orElseThrow();
        assertEquals(1, planningJobMapper.markFailed(jobId, claim.executionToken(), "PROCESSING_FAILED", null));

        var details = data(send(HttpMethod.GET, PATH + "/" + jobId + "/result", null, 200));
        assertEquals("failed", details.path("status").asText());
        assertEquals("No specific failure reason was recorded for this job.", details.path("errorMessage").asText());
        assertTrue(details.path("routes").isEmpty());
        assertEquals(1, details.path("unassignedTaskIds").size());
        assertEquals(task, details.path("unassignedTaskIds").get(0).asLong());
        var unassigned = details.path("unassignedTasks");
        assertEquals(1, unassigned.size());
        assertEquals(task, unassigned.get(0).path("id").asLong());
        assertEquals("Warehouse", unassigned.get(0).path("warehouseName").asText());
        assertEquals("Shop", unassigned.get(0).path("storeNameSnapshot").asText());
        assertEquals("ready", unassigned.get(0).path("status").asText());
        assertTrue(unassigned.get(0).path("receiveWindowStart").isString());
    }

    private Map<String, Object> body(int returnAfterHours) {
        return body(returnAfterHours, List.of(task));
    }

    private Map<String, Object> body(int returnAfterHours, List<Long> taskIds) {
        return Map.of("requestKey", "planning-test", "taskIds", taskIds,
                "plannedDepartureAt", departure.toString(),
                "vehicles", List.of(Map.of("vehicleId", vehicle, "driverId", driver,
                        "latestReturnAt", departure.plusHours(returnAfterHours).toString())));
    }

    private int planningFlag() {
        return jdbc.queryForObject("SELECT planning_submitted FROM delivery_tasks WHERE id=?", Integer.class, task);
    }

    private int jobCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM planning_jobs", Integer.class);
    }
}
