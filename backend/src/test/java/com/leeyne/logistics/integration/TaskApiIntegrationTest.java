package com.leeyne.logistics.integration;

import com.leeyne.logistics.mapper.OperationLogMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class TaskApiIntegrationTest extends MySqlIntegrationSupport {
    private static final String DATE = "2026-11-09";

    @MockitoSpyBean OperationLogMapper logs;

    @Test
    void creationUsesStoreDefaultsAndPersistsUtcAndAuditFields() throws Exception {
        long depot = activeWarehouse("North"), store = store("Shop");
        JsonNode created = create(depot, store, "  EXT-001  ");
        long id = id(created);
        assertEquals("North", created.path("warehouseName").asText());
        assertEquals("Shop", created.path("storeNameSnapshot").asText());
        assertEquals("Shop address", created.path("deliveryAddress").asText());
        assertEquals("EXT-001", created.path("externalTaskNo").asText());
        assertEquals("manual", created.path("sourceType").asText());
        assertEquals("pending_ready", created.path("status").asText());
        assertEquals(1, version(created));
        assertEquals(900, created.path("serviceDurationSeconds").asInt());
        assertEquals(OffsetDateTime.parse(DATE + "T07:00:00+08:00"),
                OffsetDateTime.parse(created.path("receiveWindowStart").asText()));
        assertEquals(LocalDateTime.parse("2026-11-08T23:00:00"), jdbc.queryForObject(
                "SELECT receive_window_start FROM delivery_tasks WHERE id=?", LocalDateTime.class, id));
        assertEquals(OPERATOR_ID, jdbc.queryForObject(
                "SELECT created_by FROM delivery_tasks WHERE id=?", Long.class, id));
        var createdAt = OffsetDateTime.parse(created.path("createdAt").asText());
        var pattern = DateTimeFormatter.ofPattern("yyMMddHHmmss", Locale.ROOT);
        assertEquals("FAFUTK" + createdAt.format(pattern) + String.format(Locale.ROOT, "%04d", id),
                created.path("displayCode").asText());
        assertEquals(created, detail(id));
    }

    @Test
    void externalNumberIsUniqueWithinEachWarehouse() throws Exception {
        long north = activeWarehouse("North"), south = activeWarehouse("South"), store = store("Shop");
        create(north, store, "EXT-1");
        error(HttpMethod.POST, "/tasks", createBody(north, store, " EXT-1 "), 409, "TASK_EXTERNAL_NO_DUPLICATE");
        create(south, store, "EXT-1");
        create(north, store, null);
        create(north, store, "   ");
        assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM delivery_tasks", Integer.class));
    }

    @Test
    void invalidReceivingWindowAndDisabledReferencesDoNotWrite() throws Exception {
        long depot = activeWarehouse("North"), store = store("Shop");
        var body = createBody(depot, store, null);
        body.put("receiveWindowStart", "09:00:00");
        error(HttpMethod.POST, "/tasks", body, 400, "TASK_RECEIVE_WINDOW_INVALID");
        body.put("receiveWindowEnd", "10:00:00");
        body.put("serviceDurationSeconds", 3601);
        error(HttpMethod.POST, "/tasks", body, 400, "TASK_SERVICE_DURATION_INVALID");
        long disabled = id(warehouse("Disabled", "Closed depot"));
        error(HttpMethod.POST, "/tasks", createBody(disabled, store, null), 409, "WAREHOUSE_DISABLED");
        send(HttpMethod.PATCH, "/stores/" + store + "/status", Map.of("enabled", false, "version", 1), 200);
        error(HttpMethod.POST, "/tasks", createBody(depot, store, null), 409, "STORE_DISABLED");
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM delivery_tasks", Integer.class));
    }

    @Test
    void paginationAndEveryMutationEnforceWarehouseScope() throws Exception {
        long north = activeWarehouse("North"), south = activeWarehouse("South"), store = store("Shop");
        user("dispatcher_north", "13800000003", "dispatcher", north);
        user("driver_north", "13800000004", "driver", north);
        ApiClient dispatcher = login("dispatcher_north", "123456");
        ApiClient driver = login("driver_north", "123456");
        var own = data(call(dispatcher, HttpMethod.POST, "/tasks", createBody(null, store, "NORTH"), 201));
        assertEquals(north, own.path("warehouseId").asLong());
        long other = id(create(south, store, "SOUTH"));
        String filter = "/tasks?businessDate=" + DATE + "&status=pending_ready&size=1";
        assertEquals(2, data(send(HttpMethod.GET, filter, null, 200)).path("total").asInt());
        var scoped = data(call(dispatcher, HttpMethod.GET, filter, null, 200));
        assertEquals(1, scoped.path("total").asInt());
        assertEquals(id(own), id(scoped.path("records").get(0)));

        call(dispatcher, HttpMethod.GET, "/tasks?warehouseId=" + south, null, 403);
        call(dispatcher, HttpMethod.POST, "/tasks", createBody(south, store, null), 403);
        call(dispatcher, HttpMethod.GET, "/tasks/" + other, null, 403);
        call(dispatcher, HttpMethod.PUT, "/tasks/" + other, updateBody(store, 1, "200", "changed"), 403);
        call(dispatcher, HttpMethod.PATCH, "/tasks/" + other + "/ready", Map.of("version", 1), 403);
        call(dispatcher, HttpMethod.PATCH, "/tasks/" + other + "/cancel", Map.of("version", 1, "reason", "closed"), 403);
        call(dispatcher, HttpMethod.DELETE, "/tasks/" + other + "?version=1", null, 403);
        call(driver, HttpMethod.GET, "/tasks", null, 403);
        call(driver, HttpMethod.POST, "/tasks", createBody(null, store, null), 403);
        assertEquals(1, version(detail(other)));
        assertEquals(0, logCount(other));
    }

    @Test
    void storeOptionsAreLimitedToEnabledStoresAndTaskRoles() throws Exception {
        long depot = activeWarehouse("North");
        long enabled = store("Open shop"), disabled = store("Closed shop");
        send(HttpMethod.PATCH, "/stores/" + disabled + "/status", Map.of("enabled", false, "version", 1), 200);
        user("dispatcher_north", "13800000003", "dispatcher", depot);
        user("driver_north", "13800000004", "driver", depot);

        String path = "/tasks/store-options?name=shop&size=1";
        ApiClient dispatcher = login("dispatcher_north", "123456");
        var page = data(call(dispatcher, HttpMethod.GET, path, null, 200));
        assertEquals(1, page.path("total").asInt());
        var option = page.path("records").get(0);
        assertEquals(enabled, id(option));
        assertEquals(900, option.path("defaultServiceDurationSeconds").asInt());
        assertFalse(option.has("remark"));

        call(dispatcher, HttpMethod.GET, "/stores", null, 403);
        call(login("driver_north", "123456"), HttpMethod.GET, path, null, 403);
        call(new ApiClient(), HttpMethod.GET, path, null, 401);
    }

    @Test
    void changingOnlyRemarkPreservesReadyAndSnapshotButChangingDeliveryResetsReady() throws Exception {
        long depot = activeWarehouse("North"), store = store("Shop");
        long id = id(create(depot, store, null));
        JsonNode ready = markReady(id, 1);
        assertEquals("ready", ready.path("status").asText());
        jdbc.update("UPDATE stores SET name = ?, address = ? WHERE id = ?", "Renamed", "New address", store);

        var note = data(send(HttpMethod.PUT, "/tasks/" + id, updateBody(store, 2, "120.500", "note"), 200));
        assertEquals("ready", note.path("status").asText());
        assertEquals(3, version(note));
        assertEquals("Shop", note.path("storeNameSnapshot").asText());
        assertEquals("Shop address", note.path("deliveryAddress").asText());
        error(HttpMethod.PUT, "/tasks/" + id, updateBody(store, 2, "150", "note"), 409, "DATA_VERSION_CONFLICT");

        var changed = data(send(HttpMethod.PUT, "/tasks/" + id, updateBody(store, 3, "150", "note"), 200));
        assertEquals("pending_ready", changed.path("status").asText());
        assertEquals(4, version(changed));
        assertEquals(0, new BigDecimal("150").compareTo(changed.path("weightKg").decimalValue()));
        assertEquals(4, version(data(send(HttpMethod.PUT, "/tasks/" + id,
                updateBody(store, 4, "150.000", "note"), 200))));
    }

    @Test
    void changingStoreRefreshesSnapshotAndUsesEnabledTarget() throws Exception {
        long depot = activeWarehouse("North"), first = store("First"), second = store("Second");
        long id = id(create(depot, first, null));
        var changed = data(send(HttpMethod.PUT, "/tasks/" + id, updateBody(second, 1, "120.5", ""), 200));
        assertEquals(second, changed.path("storeId").asLong());
        assertEquals("Second address", changed.path("deliveryAddress").asText());
        send(HttpMethod.PATCH, "/stores/" + first + "/status", Map.of("enabled", false, "version", 1), 200);
        error(HttpMethod.PUT, "/tasks/" + id, updateBody(first, 2, "120.5", ""), 409, "STORE_DISABLED");
        assertEquals(second, detail(id).path("storeId").asLong());
    }

    @Test
    void readyTasksMustBeCancelledBeforeDeletionAndLeaveAuditTrail() throws Exception {
        long id = id(create(activeWarehouse("North"), store("Shop"), null));
        assertTrue(detail(id).path("deletable").asBoolean());
        assertFalse(markReady(id, 1).path("deletable").asBoolean());
        error(HttpMethod.PATCH, "/tasks/" + id + "/ready", Map.of("version", 1), 409, "DATA_VERSION_CONFLICT");
        error(HttpMethod.DELETE, "/tasks/" + id + "?version=2", null, 409, "TASK_CANNOT_DELETE");
        var cancelled = cancel(id, 2);
        assertEquals("cancelled", cancelled.path("status").asText());
        assertTrue(cancelled.path("deletable").asBoolean());
        assertEquals("store closed", cancelled.path("cancelReason").asText());
        assertEquals(OPERATOR_ID, cancelled.path("cancelledBy").asLong());
        assertEquals("fixture_operator", cancelled.path("cancelledByUsername").asText());
        assertEquals("Fixture Operator", cancelled.path("cancelledByName").asText());
        var cancelledPage = data(send(HttpMethod.GET, "/tasks?status=cancelled", null, 200));
        assertEquals(cancelled, cancelledPage.path("records").get(0));
        assertTrue(cancelled.path("cancelledAt").isString());
        assertEquals(3, version(cancelled));
        assertEquals("ready", jdbc.queryForObject(
                "SELECT cancelled_from_status FROM delivery_tasks WHERE id=?", String.class, id));
        assertEquals("store closed", jdbc.queryForObject(
                "SELECT cancel_reason FROM delivery_tasks WHERE id=?", String.class, id));
        assertEquals(OPERATOR_ID, jdbc.queryForObject(
                "SELECT cancelled_by FROM delivery_tasks WHERE id=?", Long.class, id));
        send(HttpMethod.DELETE, "/tasks/" + id + "?version=3", null, 204);
        error(HttpMethod.GET, "/tasks/" + id, null, 404, "TASK_NOT_FOUND");
        assertEquals(java.util.List.of("task_ready", "task_cancel", "task_delete"), jdbc.queryForList(
                "SELECT action FROM operation_logs WHERE entity_id=? ORDER BY id", String.class, id));
        var audit = JSON.readTree(jdbc.queryForObject(
                "SELECT details FROM operation_logs WHERE entity_id=? AND action='task_delete'", String.class, id));
        assertEquals("cancelled", audit.path("status").asText());
        assertEquals(3, audit.path("version").asInt());
    }

    @Test
    void pendingTaskCanBeDeletedButPlanningHistorySurvivesCancellation() throws Exception {
        long depot = activeWarehouse("North"), store = store("Shop");
        long pending = id(create(depot, store, null));
        error(HttpMethod.DELETE, "/tasks/" + pending + "?version=0", null, 400, "INVALID_ARGUMENT");
        error(HttpMethod.DELETE, "/tasks/" + pending + "?version=2", null, 409, "DATA_VERSION_CONFLICT");
        send(HttpMethod.DELETE, "/tasks/" + pending + "?version=1", null, 204);
        assertEquals(1, logCount(pending));

        long planned = id(create(depot, store, null));
        markReady(planned, 1);
        jdbc.update("UPDATE delivery_tasks SET planning_submitted=1 WHERE id=?", planned);
        assertFalse(cancel(planned, 2).path("deletable").asBoolean());
        error(HttpMethod.DELETE, "/tasks/" + planned + "?version=3", null, 409, "TASK_CANNOT_DELETE");
        assertEquals("cancelled", detail(planned).path("status").asText());
        assertEquals(2, logCount(planned));
    }

    @Test
    void auditInsertFailureRollsBackStateChangeAndDeletion() throws Exception {
        long id = id(create(activeWarehouse("North"), store("Shop"), null));
        doReturn(0).when(logs).insertTaskStatusChange(eq(OPERATOR_ID), any(), eq("task_ready"), eq("ready"));
        assertThrows(jakarta.servlet.ServletException.class, () -> markReady(id, 1));
        assertEquals("pending_ready", detail(id).path("status").asText());
        assertEquals(1, version(detail(id)));

        doReturn(0).when(logs).insertTaskDelete(eq(OPERATOR_ID), any());
        assertThrows(jakarta.servlet.ServletException.class,
                () -> send(HttpMethod.DELETE, "/tasks/" + id + "?version=1", null, 204));
        assertEquals(1, version(detail(id)));
        assertEquals(0, logCount(id));
    }

    @Test
    void cancellingAnAlreadyCancelledTaskReturnsLocalizedConflict() throws Exception {
        long id = id(create(activeWarehouse("North"), store("Shop"), null));
        cancel(id, 1);
        var response = mvc.perform(authenticated(request(HttpMethod.PATCH,
                PREFIX + "/tasks/" + id + "/cancel").contextPath(PREFIX))
                .header("Accept-Language", "zh-CN")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("reason", "store closed", "version", 2)))).andReturn();
        assertEquals(409, response.getResponse().getStatus());
        assertEquals("TASK_CANNOT_CANCEL", data(response).path("errorCode").asText());
        assertEquals("只有待备齐或已备齐的任务可以取消", data(response).path("detail").asText());
    }

    private long activeWarehouse(String name) throws Exception {
        long id = id(warehouse(name, name + " address"));
        jdbc.update("UPDATE warehouses SET enabled=1 WHERE id=?", id);
        return id;
    }

    private long store(String name) throws Exception {
        return id(data(send(HttpMethod.POST, "/stores", Map.of(
                "name", name, "address", name + " address", "longitude", 119.3, "latitude", 26.0,
                "defaultReceiveStart", "07:00:00", "defaultReceiveEnd", "08:00:00",
                "defaultServiceDurationSeconds", 900), 201)));
    }

    private Map<String, Object> createBody(Long warehouse, long store, String external) {
        var body = new HashMap<String, Object>();
        if (warehouse != null) body.put("warehouseId", warehouse);
        if (external != null) body.put("externalTaskNo", external);
        body.put("storeId", store);
        body.put("businessDate", DATE);
        body.put("weightKg", new BigDecimal("120.5"));
        body.put("volumeM3", new BigDecimal("1.25"));
        return body;
    }

    private Map<String, Object> updateBody(long store, int version, String weight, String remark) {
        return Map.of("storeId", store, "businessDate", DATE, "weightKg", new BigDecimal(weight),
                "volumeM3", new BigDecimal("1.25"), "receiveWindowStart", "07:00:00",
                "receiveWindowEnd", "08:00:00", "serviceDurationSeconds", 900, "version", version, "remark", remark);
    }

    private JsonNode create(long warehouse, long store, String external) throws Exception {
        return data(send(HttpMethod.POST, "/tasks", createBody(warehouse, store, external), 201));
    }

    private JsonNode detail(long id) throws Exception {
        return data(send(HttpMethod.GET, "/tasks/" + id, null, 200));
    }

    private JsonNode markReady(long id, int version) throws Exception {
        return data(send(HttpMethod.PATCH, "/tasks/" + id + "/ready", Map.of("version", version), 200));
    }

    private JsonNode cancel(long id, int version) throws Exception {
        return data(send(HttpMethod.PATCH, "/tasks/" + id + "/cancel",
                Map.of("version", version, "reason", " store closed "), 200));
    }

    private int logCount(long id) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM operation_logs WHERE entity_type='delivery_task' AND entity_id=?", Integer.class, id);
    }

    private static long id(JsonNode node) { return node.path("id").asLong(); }
    private static int version(JsonNode node) { return node.path("version").asInt(); }
}
