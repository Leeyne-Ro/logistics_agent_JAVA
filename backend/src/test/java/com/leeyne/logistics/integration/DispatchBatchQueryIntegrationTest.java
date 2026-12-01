package com.leeyne.logistics.integration;

import com.leeyne.logistics.service.AmapClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verifyNoInteractions;

class DispatchBatchQueryIntegrationTest extends MySqlIntegrationSupport {
    @MockitoBean AmapClient amap;

    private static final String PATH = "/dispatch-batches";
    private static final long BATCH = 10001;
    private static final long ROUTE = 11001;
    private long warehouse;
    private long otherWarehouse;
    private long task;
    private final LocalDate businessDate = LocalDate.now(ZoneOffset.ofHours(8)).plusDays(1);

    @BeforeEach
    void prepareIndependentBatch() throws Exception {
        warehouse = warehouseId();
        otherWarehouse = warehouse("Other warehouse", "Other address").path("id").asLong();
        jdbc.update("UPDATE warehouses SET enabled=1 WHERE id=?", warehouse);
        long store = data(send(HttpMethod.POST, "/stores", Map.of("name", "Saved shop", "address", "Saved shop address",
                "longitude", 119.3, "latitude", 26.0), 201)).path("id").asLong();
        task = createTask(store);
        long secondTask = createTask(store);
        insertBatch(BATCH, warehouse, businessDate, "batch-one");
        insertBatch(BATCH + 1, warehouse, businessDate.plusDays(1), "batch-two");
        insertBatch(BATCH + 2, otherWarehouse, businessDate, "batch-other");
        jdbc.update("UPDATE dispatch_batches SET status='completed' WHERE id=?", BATCH + 1);

        String resource = JSON.writeValueAsString(Map.of(
                "vehicle", Map.of("id", 700, "plateNumber", "闽A9T622"),
                "driver", Map.of("id", 800, "name", "Saved driver")));
        String map = JSON.writeValueAsString(Map.of("source", "amap_driving", "vehicleId", 700,
                "stops", List.of(Map.of("taskId", task, "longitude", 119.3, "latitude", 26.0)),
                "segments", List.of(List.of(List.of(119.2, 26.0), List.of(119.3, 26.0)))));
        jdbc.update("""
                INSERT INTO routes (id,batch_id,warehouse_id,vehicle_id,driver_id,status,
                    planned_departure_at,planned_return_at,latest_return_at,
                    distance_m,travel_seconds,waiting_seconds,service_seconds,total_weight_kg,total_volume_m3,
                    resource_snapshot,map_snapshot)
                VALUES (?,?,?,700,800,'assigned',?,?,?,2000,1200,3000,1800,200,2,?,?)
                """, ROUTE, BATCH, warehouse, businessDate.atTime(0, 0), businessDate.atTime(1, 25),
                businessDate.atTime(4, 0), resource, map);
        JsonNode taskDetails = data(send(HttpMethod.GET, "/tasks/" + task, null, 200));
        insertStop(2, secondTask, data(send(HttpMethod.GET, "/tasks/" + secondTask, null, 200)));
        insertStop(1, task, taskDetails);
    }

    @Test
    void filtersAndPaginatesWithConsistentTotals() throws Exception {
        var all = data(send(HttpMethod.GET, PATH + "?size=1", null, 200));
        assertEquals(3, all.path("total").asInt());
        assertEquals(3, all.path("totalPages").asInt());
        assertEquals(1, all.path("records").size());
        assertEquals(BATCH + 2, all.path("records").get(0).path("id").asLong());
        var next = data(send(HttpMethod.GET, PATH + "?size=1&page=2", null, 200));
        assertEquals(BATCH + 1, next.path("records").get(0).path("id").asLong());

        var filtered = data(send(HttpMethod.GET, PATH + "?warehouseId=" + warehouse
                + "&businessDate=" + businessDate + "&status=pending_departure", null, 200));
        assertEquals(1, filtered.path("total").asInt());
        var batch = filtered.path("records").get(0);
        assertEquals(BATCH, batch.path("id").asLong());
        assertEquals("Snapshot warehouse", batch.path("warehouseName").asText());
        assertEquals("Fixture Operator", batch.path("adoptedByName").asText());
        assertEquals(businessDate.atStartOfDay().toInstant(ZoneOffset.UTC),
                OffsetDateTime.parse(batch.path("plannedDepartureAt").asText()).toInstant());
        verifyNoInteractions(amap);
    }

    @Test
    void detailReturnsDecodedSnapshotsAndOrderedStops() throws Exception {
        jdbc.update("UPDATE warehouses SET name='Renamed warehouse' WHERE id=?", warehouse);
        jdbc.update("UPDATE delivery_tasks SET store_name_snapshot='Edited live shop' WHERE id=?", task);

        var detail = data(send(HttpMethod.GET, PATH + "/" + BATCH, null, 200));
        assertEquals("Snapshot warehouse", detail.path("warehouseName").asText());
        assertEquals("Saved warehouse address", detail.path("warehouseSnapshot").path("address").asText());
        assertEquals(1, detail.path("routes").size());
        var route = detail.path("routes").get(0);
        assertEquals("闽A9T622", route.path("resourceSnapshot").path("vehicle").path("plateNumber").asText());
        assertEquals("Saved driver", route.path("resourceSnapshot").path("driver").path("name").asText());
        var stops = route.path("stops");
        assertEquals(2, stops.size());
        assertEquals(1, stops.get(0).path("sequenceNo").asInt());
        assertEquals(2, stops.get(1).path("sequenceNo").asInt());
        assertEquals("Saved shop", stops.get(0).path("taskSnapshot").path("storeNameSnapshot").asText());
        assertFalse(stops.get(0).path("taskSnapshot").path("displayCode").asText().isBlank());
        assertEquals(businessDate.atTime(1, 0).toInstant(ZoneOffset.UTC),
                OffsetDateTime.parse(stops.get(0).path("arrivalAt").asText()).toInstant());
        verifyNoInteractions(amap);
    }

    @Test
    void mapRemainsReadableWithNoPlanningRecordsAndUnavailableAmap() throws Exception {
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM planning_jobs", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM planning_job_results", Integer.class));
        var map = data(send(HttpMethod.GET, PATH + "/" + BATCH + "/map-data", null, 200));
        var saved = JSON.readTree(jdbc.queryForObject("SELECT map_snapshot FROM routes WHERE id=?", String.class, ROUTE));
        assertEquals("amap_driving", map.path("source").asText());
        assertEquals(BATCH, map.path("batchId").asLong());
        assertEquals(saved, map.path("routes").get(0));
        assertEquals(map, data(send(HttpMethod.GET, PATH + "/" + BATCH + "/map-data", null, 200)));
        verifyNoInteractions(amap);
    }

    @Test
    void dispatcherAndWarehouseAdminAreScopedToTheirOwnWarehouse() throws Exception {
        user("batch_dispatcher", "13800000002", "dispatcher", warehouse);
        user("batch_admin", "13800000003", "warehouse_admin", warehouse);
        for (String username : List.of("batch_dispatcher", "batch_admin")) {
            var client = login(username, "123456");
            var list = data(call(client, HttpMethod.GET, PATH, null, 200));
            assertEquals(2, list.path("total").asInt());
            call(client, HttpMethod.GET, PATH + "?warehouseId=" + otherWarehouse, null, 403);
            call(client, HttpMethod.GET, PATH + "/" + BATCH, null, 200);
            call(client, HttpMethod.GET, PATH + "/" + BATCH + "/map-data", null, 200);
            call(client, HttpMethod.GET, PATH + "/" + (BATCH + 2), null, 403);
            call(client, HttpMethod.GET, PATH + "/" + (BATCH + 2) + "/map-data", null, 403);
        }
    }

    @Test
    void driverAndAnonymousRequestsAreDenied() throws Exception {
        user("batch_driver", "13800000004", "driver", warehouse);
        var client = login("batch_driver", "123456");
        for (String path : List.of(PATH, PATH + "/" + BATCH, PATH + "/" + BATCH + "/map-data")) {
            call(client, HttpMethod.GET, path, null, 403);
            call(null, HttpMethod.GET, path, null, 401);
        }
    }

    @Test
    void rejectsInvalidFiltersAndMissingBatches() throws Exception {
        error(HttpMethod.GET, PATH + "?page=0", null, 400, "PAGE_NUMBER_INVALID");
        error(HttpMethod.GET, PATH + "?size=101", null, 400, "PAGE_SIZE_INVALID");
        error(HttpMethod.GET, PATH + "?warehouseId=0", null, 400, "WAREHOUSE_ID_INVALID");
        error(HttpMethod.GET, PATH + "?status=unknown", null, 400, "INVALID_ARGUMENT");
        error(HttpMethod.GET, PATH + "/0", null, 400, "INVALID_ARGUMENT");
        error(HttpMethod.GET, PATH + "/0/map-data", null, 400, "INVALID_ARGUMENT");
        error(HttpMethod.GET, PATH + "/" + Long.MAX_VALUE, null, 404, "DISPATCH_BATCH_NOT_FOUND");
        error(HttpMethod.GET, PATH + "/" + Long.MAX_VALUE + "/map-data", null, 404, "DISPATCH_BATCH_NOT_FOUND");
    }

    private void insertBatch(long id, long warehouseId, LocalDate date, String number) {
        String snapshot = JSON.writeValueAsString(Map.of("name", "Snapshot warehouse", "address", "Saved warehouse address",
                "longitude", 119.2, "latitude", 26.0));
        jdbc.update("""
                INSERT INTO dispatch_batches (id,batch_no,warehouse_id,business_date,planned_departure_at,
                    warehouse_snapshot,route_count,task_count,adopted_by,adopted_at,created_at)
                VALUES (?,?,?,?,?,?,1,2,?,'2030-01-01 00:00:00','2030-01-01 00:00:00')
                """, id, number, warehouseId, date, date.atStartOfDay(), snapshot, OPERATOR_ID);
    }

    private long createTask(long storeId) throws Exception {
        return data(send(HttpMethod.POST, "/tasks", Map.of("warehouseId", warehouse, "storeId", storeId,
                "businessDate", businessDate.toString(), "weightKg", 100, "volumeM3", 1,
                "receiveWindowStart", "09:00:00", "receiveWindowEnd", "12:00:00", "serviceDurationSeconds", 900), 201))
                .path("id").asLong();
    }

    private void insertStop(int sequence, long taskId, JsonNode taskSnapshot) {
        jdbc.update("""
                INSERT INTO route_stops (route_id,task_id,sequence_no,task_snapshot,arrival_at,service_start_at,departure_at)
                VALUES (?,?,?,?,?,?,?)
                """, ROUTE, taskId, sequence, JSON.writeValueAsString(taskSnapshot), businessDate.atTime(1, 0),
                businessDate.atTime(1, 5), businessDate.atTime(1, 20));
    }
}
