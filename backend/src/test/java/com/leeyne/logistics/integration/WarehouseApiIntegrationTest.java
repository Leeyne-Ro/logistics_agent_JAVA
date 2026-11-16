package com.leeyne.logistics.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Module-specific HTTP/SQL integration tests. */
class WarehouseApiIntegrationTest extends MySqlIntegrationSupport {
    @Test
    void warehouseCreateNormalizesInputAndReturnsDatabaseDefaultsAndDates() throws Exception {
        JsonNode created = warehouse("  Main  ", "  Address  ");
        assertEquals("Main", created.path("name").asText());
        assertEquals("Address", created.path("address").asText());
        assertFalse(created.path("enabled").asBoolean());
        assertEquals(1, created.path("version").asInt());
        assertTrue(created.path("id").asLong() > 0);
        assertFalse(created.path("displayCode").asText().isBlank());
        assertFalse(created.path("createdAt").isNull());
        assertFalse(created.path("updatedAt").isNull());
        assertEquals(created, data(send(HttpMethod.GET, "/warehouses/" + created.path("id").asLong(), null, 200)));
    }

    @Test
    void warehouseDuplicateLocationIsRejectedEvenWhenDisabled() throws Exception {
        warehouse("First", "Address");
        error(HttpMethod.POST, "/warehouses", warehouseBody("Other", " Address "), 409, "WAREHOUSE_LOCATION_DUPLICATE");
        assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM warehouses", Long.class));
    }

    @ParameterizedTest
    @CsvSource({"name,blank", "address,blank", "longitude,181", "latitude,-91", "longitude,119.12345678"})
    void warehouseRejectsInvalidFields(String field, String value) throws Exception {
        Map<String, Object> body = warehouseBody("Valid", "Address");
        body.put(field, value.equals("blank") ? " " : new java.math.BigDecimal(value));
        JsonNode response = data(send(HttpMethod.POST, "/warehouses", body, 400));
        assertTrue(response.path("errors").has(field));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM warehouses", Long.class));
    }

    @Test
    void warehouseNotFoundAndInvalidIdReturnBusinessErrors() throws Exception {
        error(HttpMethod.GET, "/warehouses/0", null, 400, "WAREHOUSE_ID_INVALID");
        error(HttpMethod.GET, "/warehouses/999999", null, 404, "WAREHOUSE_NOT_FOUND");
    }

    @Test
    void warehouseNameFilterUsesSameNormalizedKeywordForRowsAndCount() throws Exception {
        warehouse("Alpha", "A"); warehouse("Beta", "B");
        JsonNode page = data(send(HttpMethod.GET, "/warehouses?name=%20Alpha%20", null, 200));
        assertEquals(1, page.path("total").asInt());
        assertEquals(1, page.path("records").size());
        assertEquals("Alpha", page.path("records").get(0).path("name").asText());
    }

    @Test
    void warehouseEnabledFilterAndPaginationAreConsistent() throws Exception {
        warehouse("One", "A"); long second = warehouse("Two", "B").path("id").asLong();
        jdbc.update("UPDATE warehouses SET enabled = 1 WHERE id = ?", second);
        JsonNode enabled = data(send(HttpMethod.GET, "/warehouses?enabled=true", null, 200));
        assertEquals(1, enabled.path("total").asInt());
        assertTrue(enabled.path("records").get(0).path("enabled").asBoolean());
        JsonNode page = data(send(HttpMethod.GET, "/warehouses?page=2&size=1", null, 200));
        assertEquals(2, page.path("total").asInt()); assertEquals(2, page.path("totalPages").asInt());
        assertEquals(1, page.path("records").size());
        assertEquals(0, data(send(HttpMethod.GET, "/warehouses?page=3&size=1", null, 200)).path("records").size());
    }

    @ParameterizedTest
    @CsvSource({"/warehouses?page=0,PAGE_NUMBER_INVALID", "/warehouses?size=101,PAGE_SIZE_INVALID"})
    void paginationRejectsInvalidArguments(String path, String code) throws Exception {
        error(HttpMethod.GET, path, null, 400, code);
    }

    @Test
    void warehouseUpdateIncrementsVersionAndRejectsStaleRequest() throws Exception {
        JsonNode before = warehouse("Old", "Address"); long id = before.path("id").asLong();
        Map<String, Object> body = warehouseBody(" New ", "Address"); body.put("version", 1);
        JsonNode after = data(send(HttpMethod.PUT, "/warehouses/" + id, body, 200));
        assertEquals("New", after.path("name").asText()); assertEquals(2, after.path("version").asInt());
        assertEquals(before.path("createdAt"), after.path("createdAt")); assertFalse(after.path("enabled").asBoolean());
        error(HttpMethod.PUT, "/warehouses/" + id, body, 409, "DATA_VERSION_CONFLICT");
    }

    @Test
    void warehouseUpdateRejectsDuplicateLocationAndMissingWarehouse() throws Exception {
        warehouse("One", "A"); long id = warehouse("Two", "B").path("id").asLong();
        Map<String, Object> body = warehouseBody("Two", "A"); body.put("version", 1);
        error(HttpMethod.PUT, "/warehouses/" + id, body, 409, "WAREHOUSE_LOCATION_DUPLICATE");
        error(HttpMethod.PUT, "/warehouses/999999", body, 404, "WAREHOUSE_NOT_FOUND");
        assertEquals("B", data(send(HttpMethod.GET, "/warehouses/" + id, null, 200)).path("address").asText());
    }

    @ParameterizedTest
    @CsvSource({"/warehouses,0", "/warehouses,-1"})
    void updateRejectsNonPositiveVersion(String resource, int version) throws Exception {
        long id;
        Map<String, Object> body;
        if (resource.equals("/warehouses")) {
            id = warehouseId(); body = warehouseBody("Test", "Address"); body.put("version", version);
        } else {
            id = user("admin", "13800000001", "system_admin", null).path("id").asLong();
            body = new HashMap<>(Map.of("username", "admin", "name", "Test", "phone", "13800000001", "version", version));
        }
        JsonNode response = data(send(HttpMethod.PUT, resource + "/" + id, body, 400));
        assertTrue(response.path("errors").has("version"));
    }

    @ParameterizedTest
    @CsvSource({"/warehouses/not-a-number", "/warehouses?enabled=invalid"})
    void invalidParameterTypesReturn400(String path) throws Exception {
        send(HttpMethod.GET, path, null, 400);
    }

    @Test
    void warehouseDeletionIsNotExposed() throws Exception {
        send(HttpMethod.DELETE, "/warehouses/1", null, 405);
    }


    private JsonNode warehouseStatus(long id, boolean enabled, int version) throws Exception {
        return data(send(HttpMethod.PATCH, "/warehouses/" + id + "/status",
                Map.of("enabled", enabled, "version", version), 200));
    }

    @Test
    void warehouseEnableRequiresAdminAndDoesNotChangeDataOnFailure() throws Exception {
        JsonNode before = warehouse("Status test", "Status address");
        long id = before.path("id").asLong();
        error(HttpMethod.PATCH, "/warehouses/" + id + "/status", Map.of("enabled", true, "version", 1),
                409, "WAREHOUSE_ADMIN_REQUIRED");
        assertEquals(before, data(send(HttpMethod.GET, "/warehouses/" + id, null, 200)));
    }

    @Test
    void enableAndDisablePreserveDetailsAndProtectLastAdministrator() throws Exception {
        JsonNode before = warehouse("Status test", "Status address");
        long id = before.path("id").asLong();
        JsonNode admin = user("status_admin", "13800000001", "warehouse_admin", id);
        JsonNode enabled = warehouseStatus(id, true, 1);
        assertTrue(enabled.path("enabled").asBoolean());
        assertEquals(2, enabled.path("version").asInt());
        assertEquals(before.path("createdAt"), enabled.path("createdAt"));
        assertEquals(before.path("address"), enabled.path("address"));
        error(HttpMethod.PATCH, "/users/" + admin.path("id").asLong() + "/status",
                Map.of("enabled", false, "version", 1), 409, "WAREHOUSE_ADMIN_REQUIRED");
        assertEquals(enabled, warehouseStatus(id, true, 2));
        error(HttpMethod.PATCH, "/warehouses/" + id + "/status",
                Map.of("enabled", true, "version", 1), 409, "DATA_VERSION_CONFLICT");
        JsonNode disabled = warehouseStatus(id, false, 2);
        assertFalse(disabled.path("enabled").asBoolean());
        assertEquals(3, disabled.path("version").asInt());
        assertFalse(setStatus(admin, false).path("enabled").asBoolean());
    }

    @Test
    void disabledOrOtherWarehouseAdministratorsDoNotQualify() throws Exception {
        long id = warehouseId();
        long other = warehouse("Other warehouse", "Other address").path("id").asLong();
        user("other_admin", "13800000001", "warehouse_admin", other);
        user("driver", "13800000002", "driver", id);
        user("global_admin", "13800000003", "system_admin", null);
        JsonNode local = user("disabled_admin", "13800000004", "warehouse_admin", id);
        setStatus(local, false);
        error(HttpMethod.PATCH, "/warehouses/" + id + "/status",
                Map.of("enabled", true, "version", 1), 409, "WAREHOUSE_ADMIN_REQUIRED");
    }

    @ParameterizedTest
    @CsvSource({"0,400,WAREHOUSE_ID_INVALID", "999999,404,WAREHOUSE_NOT_FOUND"})
    void statusRejectsInvalidOrMissingWarehouseId(long id, int status, String code) throws Exception {
        error(HttpMethod.PATCH, "/warehouses/" + id + "/status",
                Map.of("enabled", true, "version", 1), status, code);
    }

    @Test
    void statusValidatesRequiredFieldsAndVersion() throws Exception {
        long id = warehouseId();
        String path = "/warehouses/" + id + "/status";
        JsonNode missingStatus = data(send(HttpMethod.PATCH, path, Map.of("version", 1), 400));
        assertEquals("Warehouse enabled status is required", missingStatus.path("errors").path("enabled").asText());
        assertTrue(data(send(HttpMethod.PATCH, path, Map.of("enabled", true), 400)).path("errors").has("version"));
        assertTrue(data(send(HttpMethod.PATCH, path, Map.of("enabled", true, "version", 0), 400)).path("errors").has("version"));
        assertEquals(1, data(send(HttpMethod.GET, "/warehouses/" + id, null, 200)).path("version").asInt());
    }

    @Test
    void statusErrorMessagesRespectRequestLanguage() throws Exception {
        long id = warehouseId();
        mvc.perform(authenticated(request(HttpMethod.PATCH, PREFIX + "/warehouses/" + id + "/status").contextPath(PREFIX))
                        .header("Accept-Language", "zh-CN").contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("enabled", true, "version", 1))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("WAREHOUSE_ADMIN_REQUIRED"))
                .andExpect(jsonPath("$.detail").value("启用的仓库必须至少保留一名启用的仓库管理员"));
    }

    @Test
    void enablingWarehouseAndDisablingLastAdminConcurrentlyPreservesInvariant() throws Exception {
        long id = warehouseId();
        JsonNode admin = user("race_admin", "13800000001", "warehouse_admin", id);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            var enable = executor.submit(() -> {
                assertTrue(start.await(10, java.util.concurrent.TimeUnit.SECONDS));
                return mvc.perform(authenticated(request(HttpMethod.PATCH, PREFIX + "/warehouses/" + id + "/status")
                        .contextPath(PREFIX)).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("enabled", true, "version", 1))))
                        .andReturn().getResponse().getStatus();
            });
            var disable = executor.submit(() -> {
                assertTrue(start.await(10, java.util.concurrent.TimeUnit.SECONDS));
                return mvc.perform(authenticated(request(HttpMethod.PATCH, PREFIX + "/users/" + admin.path("id").asLong() + "/status")
                        .contextPath(PREFIX)).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("enabled", false, "version", 1))))
                        .andReturn().getResponse().getStatus();
            });
            start.countDown();
            var results = new java.util.ArrayList<>(java.util.List.of(
                    enable.get(20, java.util.concurrent.TimeUnit.SECONDS),
                    disable.get(20, java.util.concurrent.TimeUnit.SECONDS)));
            results.sort(Integer::compareTo);
            assertEquals(java.util.List.of(200, 409), results);
        }
        int enabled = jdbc.queryForObject("SELECT enabled FROM warehouses WHERE id = ?", Integer.class, id);
        if (enabled == 1) assertTrue(userMapper.countActivateWarehouseAdmins(id) >= 1);
    }

}
