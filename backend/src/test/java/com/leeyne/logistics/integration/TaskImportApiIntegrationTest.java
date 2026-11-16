package com.leeyne.logistics.integration;

import com.leeyne.logistics.mapper.TaskMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TaskImportApiIntegrationTest extends MySqlIntegrationSupport {
    private static final String IMPORT = "/tasks/import";
    private static final String HEADER = "externalTaskNo,storeCode,businessDate,weightKg,volumeM3,"
            + "receiveWindowStart,receiveWindowEnd,serviceDurationSeconds,remark";

    @MockitoSpyBean TaskMapper taskMapper;

    @Test
    void templateDownloadsWithMatchingHeader() throws Exception {
        var response = send(HttpMethod.GET, IMPORT + "/template", null, 200).getResponse();
        assertTrue(response.getContentType().startsWith("text/csv"));
        assertTrue(response.getHeader("Content-Disposition").contains("delivery-task-import.csv"));
        assertEquals(HEADER, response.getContentAsString(StandardCharsets.UTF_8).strip());
    }

    @Test
    void previewReportsEveryFieldErrorWithRecordNumbersAndDoesNotWrite() throws Exception {
        long depot = activeWarehouse("North");
        String store = storeCode();
        String content = csv(row("VALID", store, "120.500", ""), row("BAD", store, "abc", ""));
        content = content.replace("BAD," + store + ",2026-11-09", "BAD," + store + ",2026-02-30");

        JsonNode result = data(upload(operator, "preview", depot, content, 200));
        assertEquals(depot, result.path("warehouseId").asLong());
        assertEquals(2, result.path("totalRows").asInt());
        assertEquals(1, result.path("validRows").asInt());
        assertFalse(result.path("canImport").asBoolean());
        JsonNode errors = result.path("errors");
        assertEquals(2, errors.size());
        assertRowError(errors.get(0), 3, "businessDate", "INVALID_DATE");
        assertRowError(errors.get(1), 3, "weightKg", "INVALID_NUMBER");
        assertEquals(0, taskCount());
    }

    @Test
    void previewDetectsDuplicateNumbersInsideFileAfterTrimming() throws Exception {
        long depot = activeWarehouse("North");
        String store = storeCode();
        String content = csv(row("EXT-1", store, "12", ""), row(" EXT-1 ", store, "12", ""));
        JsonNode result = data(upload(operator, "preview", depot, content, 200));
        assertFalse(result.path("canImport").asBoolean());
        assertRowError(result.path("errors").get(0), 3, "externalTaskNo", "DUPLICATE_IN_FILE");
        assertEquals(0, taskCount());
    }

    @Test
    void confirmPersistsCsvDefaultsAndRejectsRepeatWithinWarehouse() throws Exception {
        long depot = activeWarehouse("North"), otherDepot = activeWarehouse("South");
        String store = storeCode();
        String content = "\uFEFF" + csv(row("EXT-1", store, "12", "\"上午配送,请联系\""),
                row("EXT-2", store, "15", ""));
        assertTrue(data(upload(operator, "preview", depot, content, 200)).path("canImport").asBoolean());
        assertEquals(0, taskCount());
        JsonNode result = data(upload(operator, "confirm", depot, content, 201));
        assertEquals(2, result.path("importedRows").asInt());
        assertEquals(0, result.path("errors").size());
        assertEquals(2, jdbc.queryForObject(
                "SELECT COUNT(*) FROM delivery_tasks WHERE warehouse_id=? AND source_type='csv' AND status='pending_ready' AND version=1 AND created_by=?",
                Integer.class, depot, OPERATOR_ID));
        assertEquals("上午配送,请联系", jdbc.queryForObject(
                "SELECT remark FROM delivery_tasks WHERE external_task_no='EXT-1'", String.class));
        assertEquals(LocalDateTime.parse("2026-11-08T23:00:00"), jdbc.queryForObject(
                "SELECT receive_window_start FROM delivery_tasks WHERE external_task_no='EXT-1'", LocalDateTime.class));

        JsonNode duplicate = data(upload(operator, "confirm", depot, content, 422));
        assertEquals(0, duplicate.path("importedRows").asInt());
        assertEquals(2, duplicate.path("errors").size());
        assertRowError(duplicate.path("errors").get(0), 2, "externalTaskNo", "TASK_EXTERNAL_NO_DUPLICATE");
        assertEquals(2, taskCount());
        upload(operator, "confirm", otherDepot, content, 201);
        assertEquals(4, taskCount());
    }

    @Test
    void confirmRejectsWholeFileWhenOneRecordIsInvalid() throws Exception {
        long depot = activeWarehouse("North");
        String store = storeCode();
        String content = csv(row("VALID", store, "12", ""), row("BAD", store, "abc", ""));

        JsonNode rejected = data(upload(operator, "confirm", depot, content, 422));
        assertEquals(0, rejected.path("importedRows").asInt());
        assertRowError(rejected.path("errors").get(0), 3, "weightKg", "INVALID_NUMBER");
        assertEquals(0, taskCount());
    }

    @Test
    void confirmRechecksStoreAfterPreview() throws Exception {
        long depot = activeWarehouse("North");
        String store = storeCode();
        String content = csv(row("EXT-1", store, "12", ""));
        assertTrue(data(upload(operator, "preview", depot, content, 200)).path("canImport").asBoolean());

        jdbc.update("UPDATE stores SET enabled=0");
        JsonNode rejected = data(upload(operator, "confirm", depot, content, 422));
        assertEquals(0, rejected.path("importedRows").asInt());
        assertRowError(rejected.path("errors").get(0), 2, "storeCode", "STORE_DISABLED");
        assertEquals(0, taskCount());
    }

    @Test
    void secondInsertFailureRollsBackFirstInsert() throws Exception {
        long depot = activeWarehouse("North");
        String store = storeCode();
        String content = csv(row("FIRST", store, "12", ""), row("SECOND", store, "15", ""));
        doThrow(new DuplicateKeyException("simulated conflict on second write"))
                .when(taskMapper).insert(argThat(task -> task != null && "SECOND".equals(task.getExternalTaskNo())));

        var response = data(upload(operator, "confirm", depot, content, 409));
        assertEquals("TASK_EXTERNAL_NO_DUPLICATE", response.path("errorCode").asText());
        var order = inOrder(taskMapper);
        order.verify(taskMapper).insert(argThat(task -> "FIRST".equals(task.getExternalTaskNo())));
        order.verify(taskMapper).insert(argThat(task -> "SECOND".equals(task.getExternalTaskNo())));
        assertEquals(0, taskCount());
    }

    @Test
    void warehouseScopeAndRoleAreEnforcedForBothUploads() throws Exception {
        long north = activeWarehouse("North"), south = activeWarehouse("South");
        String content = csv(row("EXT-1", storeCode(), "12", ""));
        user("dispatch_csv", "13800000003", "dispatcher", north);
        user("driver_csv", "13800000004", "driver", north);
        ApiClient dispatcher = login("dispatch_csv", "123456");
        ApiClient driver = login("driver_csv", "123456");

        for (String action : new String[]{"preview", "confirm"}) {
            upload(dispatcher, action, south, content, 403);
            upload(driver, action, null, content, 403);
            upload(operator, action, null, content, 400);
        }
        JsonNode result = data(upload(dispatcher, "confirm", null, content, 201));
        assertEquals(north, result.path("warehouseId").asLong());
        assertEquals(1, taskCount());
    }

    @Test
    void invalidHeaderAndUnclosedQuotesReturnBadRequest() throws Exception {
        long depot = activeWarehouse("North");
        String store = storeCode();
        for (String content : new String[]{"wrong,header\n", csv(row("BAD", store, "12", "\"unclosed"))}) {
            var response = data(upload(operator, "preview", depot, content, 400));
            assertEquals("TASK_IMPORT_FILE_INVALID", response.path("errorCode").asText());
        }
        assertEquals(0, taskCount());
    }

    private MvcResult upload(ApiClient client, String action, Long warehouseId, String csv, int expected) throws Exception {
        var file = new MockMultipartFile("file", "tasks.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        var request = multipart(PREFIX + IMPORT + "/" + action).file(file)
                .contextPath(PREFIX).session(client.session).header(client.header, client.token)
                .header("Accept-Language", "en");
        if (warehouseId != null) {
            request.param("warehouseId", warehouseId.toString());
        }
        return mvc.perform(request).andExpect(status().is(expected)).andReturn();
    }

    private long activeWarehouse(String name) throws Exception {
        long id = warehouse(name, name + " address").path("id").asLong();
        jdbc.update("UPDATE warehouses SET enabled=1 WHERE id=?", id);
        return id;
    }

    private String storeCode() throws Exception {
        return data(send(HttpMethod.POST, "/stores", Map.of(
                "name", "Shop", "address", "Shop address", "longitude", 119.3, "latitude", 26.0,
                "defaultReceiveStart", "07:00:00", "defaultReceiveEnd", "08:00:00",
                "defaultServiceDurationSeconds", 900), 201)).path("displayCode").asText();
    }

    private int taskCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM delivery_tasks", Integer.class);
    }

    private static String csv(String... rows) {
        return HEADER + "\r\n" + String.join("\r\n", rows) + "\r\n";
    }

    private static String row(String number, String store, String weight, String remark) {
        return number + "," + store + ",2026-11-09," + weight + ",1.25,,,," + remark;
    }

    private static void assertRowError(JsonNode error, long row, String field, String code) {
        assertEquals(row, error.path("rowNumber").asLong());
        assertEquals(field, error.path("field").asText());
        assertEquals(code, error.path("code").asText());
    }
}
