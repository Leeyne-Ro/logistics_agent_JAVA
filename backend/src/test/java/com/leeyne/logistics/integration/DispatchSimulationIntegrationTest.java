package com.leeyne.logistics.integration;

import com.leeyne.logistics.config.DispatchSimulationWorker;
import com.leeyne.logistics.mapper.DispatchSimulationMapper;
import com.leeyne.logistics.mapper.OperationLogMapper;
import com.leeyne.logistics.mapper.RouteMapper;
import com.leeyne.logistics.service.DispatchSimulationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doReturn;

class DispatchSimulationIntegrationTest extends MySqlIntegrationSupport {
    private static final long BATCH = 20001;
    private static final long ROUTE_A = 21001;
    private static final long ROUTE_B = 21002;
    private static final long TASK_A = 22001;
    private static final long TASK_B = 22002;
    private static final LocalDateTime DEPARTURE = LocalDateTime.of(2030, 1, 1, 0, 0);

    @Autowired DispatchSimulationService service;
    @Autowired RouteMapper routes;
    @MockitoSpyBean DispatchSimulationMapper simulation;
    @MockitoSpyBean OperationLogMapper logs;
    private long warehouse;

    @BeforeEach
    void adoptedBatch() throws Exception {
        warehouse = warehouseId();
        jdbc.update("UPDATE warehouses SET enabled=1 WHERE id=?", warehouse);
        for (int i = 1; i <= 2; i++) {
            jdbc.update("""
                INSERT INTO vehicles (id,plate_number,warehouse_id,capacity_weight_kg,capacity_volume_m3)
                VALUES (?,?,?,1000,10)
                """, 700 + i, "SIM00" + i, warehouse);
            jdbc.update("""
                INSERT INTO users (id,username,name,phone,password_hash,role,warehouse_id)
                VALUES (?,?,?,?,'unused-test-hash','driver',?)
                """, 800 + i, "simulation_driver" + i, "Driver " + i, "1380000000" + i, warehouse);
        }
        jdbc.update("""
            INSERT INTO stores (id,name,address,longitude,latitude)
            VALUES (1,'Snapshot store','Snapshot address',119,26)
            """);
        // Self-contained adopted snapshots; no planning records or external map service.
        jdbc.update("""
            INSERT INTO dispatch_batches (id,batch_no,warehouse_id,business_date,planned_departure_at,
                warehouse_snapshot,route_count,task_count,adopted_by,adopted_at)
            VALUES (?,'simulation-batch',?,'2030-01-01',?,'{}',2,2,?,?)
            """, BATCH, warehouse, DEPARTURE, OPERATOR_ID, DEPARTURE.minusHours(1));
        insertRoute(ROUTE_A, 701, 801, 30);
        insertRoute(ROUTE_B, 702, 802, 60);
        insertTaskAndStop(TASK_A, ROUTE_A, 10);
        insertTaskAndStop(TASK_B, ROUTE_B, 40);
    }

    @Test
    void waitsUntilDepartureAndAdvancesAtExactBoundaries() {
        service.advanceBatch(BATCH, DEPARTURE.minusNanos(1000));
        assertState("pending_departure", "assigned", "assigned", "assigned", "assigned");
        assertEquals(0, eventCount());
        assertEquals(3, taskVersion(TASK_A));

        service.advanceBatch(BATCH, DEPARTURE);
        assertState("delivering", "delivering", "delivering", "delivering", "delivering");
        assertEquals(3, eventCount());
        assertEquals(4, taskVersion(TASK_A));
        assertEquals(DEPARTURE, time("routes", "simulated_departed_at", ROUTE_A));
        assertNull(time("routes", "simulated_completed_at", ROUTE_A));

        service.advanceBatch(BATCH, DEPARTURE.plusMinutes(10).minusNanos(1000));
        assertEquals("delivering", status("delivery_tasks", TASK_A));
        service.advanceBatch(BATCH, DEPARTURE.plusMinutes(10));
        assertState("delivering", "delivering", "delivering", "completed", "delivering");
        assertEquals(5, taskVersion(TASK_A));
        assertEquals(DEPARTURE.plusMinutes(10), jdbc.queryForObject(
                "SELECT simulated_completed_at FROM route_stops WHERE task_id=?", LocalDateTime.class, TASK_A));
        assertEquals(4, eventCount());
    }

    @Test
    void releasesEachRouteSeparatelyAndCompletesBatchOnlyAfterLastReturn() throws Exception {
        service.advanceBatch(BATCH, DEPARTURE.plusMinutes(30));
        assertState("delivering", "completed", "delivering", "completed", "delivering");
        assertEquals(0, routes.countResourceConflicts(701, 801, DEPARTURE, DEPARTURE.plusHours(2)));
        assertEquals(1, routes.countResourceConflicts(702, 802, DEPARTURE, DEPARTURE.plusHours(2)));

        service.advanceBatch(BATCH, DEPARTURE.plusMinutes(40));
        assertState("delivering", "completed", "delivering", "completed", "completed");
        assertEquals(1, routes.countResourceConflicts(702, 802, DEPARTURE, DEPARTURE.plusHours(2)));
        service.advanceBatch(BATCH, DEPARTURE.plusMinutes(60));
        assertState("completed", "completed", "completed", "completed", "completed");
        assertEquals(0, routes.countResourceConflicts(702, 802, DEPARTURE, DEPARTURE.plusHours(2)));
        assertEquals(3, jdbc.queryForObject("SELECT version FROM dispatch_batches WHERE id=?", Integer.class, BATCH));
        var response = data(send(HttpMethod.GET, "/dispatch-batches/" + BATCH, null, 200));
        assertEquals("completed", response.path("status").asText());
        assertEquals("completed", response.path("routes").get(0).path("status").asText());
    }

    @Test
    void catchesUpAfterDowntimeAndRemainsIdempotentAcrossFreshWorkers() {
        doReturn(DEPARTURE.plusHours(3)).when(simulation).currentUtcTime();
        new DispatchSimulationWorker(simulation, service).poll();
        assertState("completed", "completed", "completed", "completed", "completed");
        assertEquals(8, eventCount());
        assertEquals(5, taskVersion(TASK_A));
        assertEquals(5, taskVersion(TASK_B));
        var timestamps = jdbc.queryForList("SELECT updated_at FROM delivery_tasks ORDER BY id", LocalDateTime.class);

        new DispatchSimulationWorker(simulation, service).poll();
        service.advanceBatch(BATCH, DEPARTURE.plusDays(1));
        service.advanceBatch(BATCH, DEPARTURE.minusDays(1));
        assertEquals(8, eventCount());
        assertEquals(5, taskVersion(TASK_A));
        assertEquals(timestamps, jdbc.queryForList("SELECT updated_at FROM delivery_tasks ORDER BY id", LocalDateTime.class));
        assertEquals(DEPARTURE.plusMinutes(30), time("routes", "simulated_completed_at", ROUTE_A));
        assertEquals(DEPARTURE.plusMinutes(60), time("routes", "simulated_completed_at", ROUTE_B));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM operation_logs WHERE actor_id IS NOT NULL", Integer.class));
        String effectiveAt = jdbc.queryForObject("""
            SELECT JSON_UNQUOTE(JSON_EXTRACT(details,'$.effectiveAt')) FROM operation_logs
            WHERE event_key=?
            """, String.class, "route:" + ROUTE_A + ":return");
        assertEquals(DEPARTURE.plusMinutes(30).atOffset(ZoneOffset.UTC).toString(), effectiveAt);
    }

    @Test
    void repeatedPollsDuringDeliveryDoNotRepeatVersionsOrLogs() {
        service.advanceBatch(BATCH, DEPARTURE.plusMinutes(10));
        service.advanceBatch(BATCH, DEPARTURE.plusMinutes(10));
        assertEquals(4, eventCount());
        assertEquals(5, taskVersion(TASK_A));
        assertEquals(4, taskVersion(TASK_B));
    }

    @Test
    void concurrentScansCommitEachEventOnce() throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Void> advance = () -> {
                assertTrue(start.await(10, TimeUnit.SECONDS));
                service.advanceBatch(BATCH, DEPARTURE.plusHours(2));
                return null;
            };
            var first = executor.submit(advance);
            var second = executor.submit(advance);
            start.countDown();
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        }
        assertState("completed", "completed", "completed", "completed", "completed");
        assertEquals(8, eventCount());
        assertEquals(5, taskVersion(TASK_A));
    }

    @Test
    void logFailureRollsBackTasksRoutesStopsAndBatchThenNextPollRecovers() {
        doReturn(0).when(logs).insertSimulationEvent(anyLong(), eq("simulation_route_return"),
                anyString(), anyLong(), anyString(), anyString());
        assertThrows(IllegalStateException.class, () -> service.advanceBatch(BATCH, DEPARTURE.plusHours(2)));
        assertState("pending_departure", "assigned", "assigned", "assigned", "assigned");
        assertEquals(0, eventCount());
        assertEquals(3, taskVersion(TASK_A));
        assertNull(time("routes", "simulated_departed_at", ROUTE_A));
        assertEquals(List.of("pending", "pending"), jdbc.queryForList(
                "SELECT status FROM route_stops ORDER BY id", String.class));
        org.mockito.Mockito.reset(logs);
        service.advanceBatch(BATCH, DEPARTURE.plusHours(2));
        assertState("completed", "completed", "completed", "completed", "completed");
    }

    @Test
    void completesExistingPlansEvenWhenWarehouseVehiclesAndDriversAreDisabled() {
        // No live-resource lookup or enabled check is needed by an adopted snapshot.
        jdbc.update("UPDATE warehouses SET enabled=0 WHERE id=?", warehouse);
        jdbc.update("UPDATE vehicles SET enabled=0");
        jdbc.update("UPDATE users SET enabled=0 WHERE role='driver'");
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM planning_jobs", Integer.class));
        service.advanceBatch(BATCH, DEPARTURE.plusHours(2));
        assertState("completed", "completed", "completed", "completed", "completed");
    }

    @Test
    void refusesToReleaseResourcesWithMissingTaskOrIncorrectBinding() {
        jdbc.update("UPDATE delivery_tasks SET route_id=? WHERE id=?", ROUTE_B, TASK_A);
        assertThrows(IllegalStateException.class, () -> service.advanceBatch(BATCH, DEPARTURE.plusHours(2)));
        assertEquals("assigned", status("routes", ROUTE_A));
        assertEquals(0, eventCount());
        jdbc.update("DELETE FROM delivery_tasks WHERE id=?", TASK_A);
        assertThrows(IllegalStateException.class, () -> service.advanceBatch(BATCH, DEPARTURE.plusHours(2)));
        assertEquals("assigned", status("routes", ROUTE_A));
    }

    @Test
    void doesNotReturnBeforeEveryStopIsComplete() {
        jdbc.update("UPDATE route_stops SET departure_at=? WHERE task_id=?", DEPARTURE.plusMinutes(45), TASK_A);
        service.advanceBatch(BATCH, DEPARTURE.plusMinutes(30));
        assertEquals("delivering", status("routes", ROUTE_A));
        assertEquals("delivering", status("delivery_tasks", TASK_A));
        assertNull(time("routes", "simulated_completed_at", ROUTE_A));
        assertEquals(1, routes.countResourceConflicts(701, 801, DEPARTURE, DEPARTURE.plusHours(2)));
    }

    @Test
    void dueBatchQueryUsesTimeAndCursorAndSkipsCompletedBatches() {
        assertTrue(simulation.findDueBatchIds(DEPARTURE.minusSeconds(1), 0, 100).isEmpty());
        assertEquals(List.of(BATCH), simulation.findDueBatchIds(DEPARTURE, 0, 100));
        assertTrue(simulation.findDueBatchIds(DEPARTURE, BATCH, 100).isEmpty());
        service.advanceBatch(BATCH, DEPARTURE);
        assertTrue(simulation.findDueBatchIds(DEPARTURE.plusMinutes(9), 0, 100).isEmpty());
        assertEquals(List.of(BATCH), simulation.findDueBatchIds(DEPARTURE.plusMinutes(10), 0, 100));
        service.advanceBatch(BATCH, DEPARTURE.plusHours(2));
        assertTrue(simulation.findDueBatchIds(DEPARTURE.plusHours(2), 0, 100).isEmpty());
    }

    private void insertRoute(long id, long vehicleId, long driverId, int returnMinutes) {
        jdbc.update("""
            INSERT INTO routes (id,batch_id,warehouse_id,vehicle_id,driver_id,planned_departure_at,
                planned_return_at,latest_return_at,distance_m,travel_seconds,waiting_seconds,service_seconds,
                total_weight_kg,total_volume_m3,resource_snapshot,map_snapshot)
            VALUES (?,?,?,?,?,?,?, ?,2000,600,0,300,100,1,'{}','{}')
            """, id, BATCH, warehouse, vehicleId, driverId, DEPARTURE,
                DEPARTURE.plusMinutes(returnMinutes), DEPARTURE.plusHours(2));
    }

    private void insertTaskAndStop(long taskId, long routeId, int serviceEndMinutes) {
        jdbc.update("""
            INSERT INTO delivery_tasks (id,warehouse_id,store_id,business_date,store_name_snapshot,
                delivery_address,longitude,latitude,weight_kg,volume_m3,receive_window_start,receive_window_end,
                service_duration_seconds,status,planning_submitted,batch_id,route_id,created_by,updated_by,version)
            VALUES (?,?,1,'2030-01-01','Snapshot store','Snapshot address',119,26,100,1,?,?,300,
                'assigned',1,?,?,?,?,3)
            """, taskId, warehouse, DEPARTURE, DEPARTURE.plusHours(2), BATCH, routeId, OPERATOR_ID, OPERATOR_ID);
        jdbc.update("""
            INSERT INTO route_stops (route_id,task_id,sequence_no,task_snapshot,arrival_at,service_start_at,departure_at)
            VALUES (?,?,1,'{}',?,?,?)
            """, routeId, taskId, DEPARTURE.plusMinutes(serviceEndMinutes - 5),
                DEPARTURE.plusMinutes(serviceEndMinutes - 5), DEPARTURE.plusMinutes(serviceEndMinutes));
    }

    private String status(String table, long id) {
        return jdbc.queryForObject("SELECT status FROM " + table + " WHERE id=?", String.class, id);
    }

    private LocalDateTime time(String table, String column, long id) {
        return jdbc.queryForObject("SELECT " + column + " FROM " + table + " WHERE id=?", LocalDateTime.class, id);
    }

    private int taskVersion(long id) {
        return jdbc.queryForObject("SELECT version FROM delivery_tasks WHERE id=?", Integer.class, id);
    }

    private int eventCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM operation_logs WHERE event_key IS NOT NULL", Integer.class);
    }

    private void assertState(String batch, String routeA, String routeB, String taskA, String taskB) {
        assertEquals(batch, status("dispatch_batches", BATCH));
        assertEquals(routeA, status("routes", ROUTE_A));
        assertEquals(routeB, status("routes", ROUTE_B));
        assertEquals(taskA, status("delivery_tasks", TASK_A));
        assertEquals(taskB, status("delivery_tasks", TASK_B));
    }
}
