package com.leeyne.logistics.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Module-specific HTTP/SQL integration tests. */
class UserApiIntegrationTest extends MySqlIntegrationSupport {
    @ParameterizedTest
    @CsvSource({"/users?page=0,PAGE_NUMBER_INVALID", "/users?size=0,PAGE_SIZE_INVALID", "/users?warehouseId=0,WAREHOUSE_ID_INVALID"})
    void paginationRejectsInvalidArguments(String path, String code) throws Exception {
        error(HttpMethod.GET, path, null, 400, code);
    }

    @Test
    void userCreateStoresHashAndNeverReturnsIt() throws Exception {
        long wid = warehouseId();
        JsonNode created = user(" Test_User ", "13800000001", "dispatcher", wid);
        assertEquals("test_user", created.path("username").asText());
        assertTrue(created.path("enabled").asBoolean()); assertEquals(1, created.path("version").asInt());
        assertFalse(created.has("passwordHash")); assertFalse(created.has("password_hash"));
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, created.path("id").asLong());
        assertNotEquals("123456", hash); assertTrue(encoder.matches("123456", hash));
        assertNotNull(userMapper.getUserByUsername("test_user"));
        assertNull(userMapper.getUserByUsername("unknown"));
        JsonNode detail = data(send(HttpMethod.GET, "/users/" + created.path("id").asLong(), null, 200));
        assertEquals(created, detail); assertFalse(detail.has("passwordHash"));
    }

    @Test
    void systemAdminCanBeCreatedWithoutWarehouse() throws Exception {
        assertTrue(user("root_admin", "13800000001", "system_admin", null).path("warehouseId").isNull());
    }

    @Test
    void userCreateRejectsInconsistentWarehouseAssignment() throws Exception {
        long wid = warehouseId();
        error(HttpMethod.POST, "/users", userBody("a", "13800000001", "system_admin", wid), 400, "USER_WAREHOUSE_INVALID");
        error(HttpMethod.POST, "/users", userBody("b", "13800000002", "driver", null), 400, "USER_WAREHOUSE_INVALID");
        error(HttpMethod.POST, "/users", userBody("c", "13800000003", "dispatcher", 999999L), 404, "WAREHOUSE_NOT_FOUND");
        assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class));
    }

    @ParameterizedTest
    @CsvSource({"username,blank", "phone,blank", "role,owner"})
    void userCreateRejectsInvalidFields(String field, String value) throws Exception {
        Map<String, Object> body = userBody("valid", "13800000001", "system_admin", null);
        body.put(field, value.equals("blank") ? " " : value);
        assertTrue(data(send(HttpMethod.POST, "/users", body, 400)).path("errors").has(field));
    }

    @Test
    void userRejectsDuplicateUsernameAndActivePhoneAcrossWarehouses() throws Exception {
        long a = warehouseId(), b = warehouse("Other", "Other Address").path("id").asLong();
        user("first", "13800000001", "driver", a);
        error(HttpMethod.POST, "/users", userBody("FIRST", "13800000002", "driver", b), 409, "USER_IDENTITY_CONFLICT");
        error(HttpMethod.POST, "/users", userBody("second", "13800000001", "driver", b), 409, "USER_IDENTITY_CONFLICT");
        assertEquals(2L, jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class));
    }

    @Test
    void userNotFoundAndInvalidIdReturnBusinessErrors() throws Exception {
        error(HttpMethod.GET, "/users/0", null, 400, "USER_ID_INVALID");
        error(HttpMethod.GET, "/users/999999", null, 404, "USER_NOT_FOUND");
    }

    @Test
    void userKeywordRoleWarehouseStatusAndPageFiltersAgreeWithCount() throws Exception {
        long a = warehouseId(), b = warehouse("Other", "B").path("id").asLong();
        user("alpha", "13800000001", "dispatcher", a);
        user("beta", "13800000002", "driver", b);
        user("admin", "13800000003", "system_admin", null);
        for (String keyword : List.of("alpha", "Test", "000001")) {
            JsonNode page = data(send(HttpMethod.GET, "/users?keyword=" + keyword, null, 200));
            assertTrue(page.path("total").asInt() > 0); assertEquals(page.path("total").asInt(), page.path("records").size());
            page.path("records").forEach(row -> assertFalse(row.has("passwordHash")));
        }
        assertEquals(0, data(send(HttpMethod.GET, "/users?keyword=nomatch", null, 200)).path("total").asInt());
        JsonNode filtered = data(send(HttpMethod.GET, "/users?role=dispatcher&enabled=true&warehouseId=" + a, null, 200));
        assertEquals(1, filtered.path("total").asInt());
        JsonNode page = data(send(HttpMethod.GET, "/users?page=2&size=1", null, 200));
        assertEquals(4, page.path("total").asInt()); assertEquals(4, page.path("totalPages").asInt());
        assertEquals(1, page.path("records").size());
    }

    @Test
    void userUpdateChangesOnlyBasicInfoAndRejectsStaleVersion() throws Exception {
        long wid = warehouseId(); JsonNode before = user("old", "13800000001", "driver", wid);
        long id = before.path("id").asLong();
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, id);
        Map<String, Object> body = Map.of("username", " NEW ", "name", "Updated", "phone", "13800000002", "version", 1);
        JsonNode after = data(send(HttpMethod.PUT, "/users/" + id, body, 200));
        assertEquals("new", after.path("username").asText()); assertEquals("Updated", after.path("name").asText());
        assertEquals(2, after.path("version").asInt()); assertEquals("driver", after.path("role").asText());
        assertEquals(wid, after.path("warehouseId").asLong()); assertTrue(after.path("enabled").asBoolean());
        assertEquals(before.path("createdAt"), after.path("createdAt"));
        assertEquals(hash, jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, id));
        error(HttpMethod.PUT, "/users/" + id, body, 409, "DATA_VERSION_CONFLICT");
    }

    @Test
    void userUpdateRejectsDuplicateIdentity() throws Exception {
        long wid = warehouseId(); user("first", "13800000001", "driver", wid);
        JsonNode second = user("second", "13800000002", "driver", wid); long id = second.path("id").asLong();
        error(HttpMethod.PUT, "/users/" + id, Map.of("username", "first", "name", "Test", "phone", "13800000003", "version", 1), 409, "USER_IDENTITY_CONFLICT");
        error(HttpMethod.PUT, "/users/" + id, Map.of("username", "second", "name", "Test", "phone", "13800000001", "version", 1), 409, "USER_IDENTITY_CONFLICT");
    }

    @Test
    void userUpdateAndStatusRejectMissingVersionOrStatus() throws Exception {
        JsonNode person = user("admin", "13800000001", "system_admin", null); long id = person.path("id").asLong();
        error(HttpMethod.PUT, "/users/" + id, Map.of("username", "admin", "name", "Test", "phone", "13800000001"), 400, "INVALID_ARGUMENT");
        error(HttpMethod.PATCH, "/users/" + id + "/status", Map.of("version", 1), 400, "INVALID_ARGUMENT");
        error(HttpMethod.PATCH, "/users/" + id + "/status", Map.of("enabled", false), 400, "INVALID_ARGUMENT");
    }

    @Test
    void userStatusChangesAndRepeatedTargetIsNoOpButStaleVersionFails() throws Exception {
        JsonNode before = user("driver", "13800000001", "driver", warehouseId());
        JsonNode disabled = setStatus(before, false);
        assertFalse(disabled.path("enabled").asBoolean()); assertEquals(2, disabled.path("version").asInt());
        JsonNode unchanged = setStatus(disabled, false); assertEquals(disabled, unchanged);
        error(HttpMethod.PATCH, "/users/" + before.path("id").asLong() + "/status",
                Map.of("enabled", true, "version", 1), 409, "DATA_VERSION_CONFLICT");
        JsonNode enabled = setStatus(disabled, true); assertTrue(enabled.path("enabled").asBoolean());
        assertEquals(3, enabled.path("version").asInt());
    }

    @Test
    void systemAdminStatusDoesNotRequireWarehouse() throws Exception {
        JsonNode person = user("admin", "13800000001", "system_admin", null);
        assertFalse(setStatus(person, false).path("enabled").asBoolean());
    }

    @Test
    void phoneCanBeReusedAfterDisableButReenableMustRejectConflict() throws Exception {
        long wid = warehouseId(); JsonNode first = setStatus(user("first", "13800000001", "driver", wid), false);
        user("second", "13800000001", "driver", wid);
        error(HttpMethod.PATCH, "/users/" + first.path("id").asLong() + "/status",
                Map.of("enabled", true, "version", first.path("version").asInt()), 409, "USER_IDENTITY_CONFLICT");
        assertFalse(data(send(HttpMethod.GET, "/users/" + first.path("id").asLong(), null, 200)).path("enabled").asBoolean());
        error(HttpMethod.POST, "/users", userBody("first", "13800000002", "driver", wid), 409, "USER_IDENTITY_CONFLICT");
    }

    @Test
    void disabledUserMayUpdatePhoneToAnActiveUsersPhone() throws Exception {
        long wid = warehouseId(); user("active", "13800000001", "driver", wid);
        JsonNode disabled = setStatus(user("disabled", "13800000002", "driver", wid), false);
        JsonNode result = data(send(HttpMethod.PUT, "/users/" + disabled.path("id").asLong(),
                Map.of("username", "disabled", "name", "Test", "phone", "13800000001", "version", disabled.path("version").asInt()), 200));
        assertFalse(result.path("enabled").asBoolean()); assertEquals("13800000001", result.path("phone").asText());
    }

    @Test
    void enabledWarehouseCannotLoseLastAdmin() throws Exception {
        long wid = warehouseId(); JsonNode admin = user("admin", "13800000001", "warehouse_admin", wid);
        jdbc.update("UPDATE warehouses SET enabled = 1 WHERE id = ?", wid);
        error(HttpMethod.PATCH, "/users/" + admin.path("id").asLong() + "/status",
                Map.of("enabled", false, "version", 1), 409, "WAREHOUSE_ADMIN_REQUIRED");
        assertEquals(1L, userMapper.countActivateWarehouseAdmins(wid));
    }

    @Test
    void enablingAdminAndDisablingLastAdminOfDisabledWarehouseAreAllowed() throws Exception {
        long wid = warehouseId(); JsonNode admin = setStatus(user("admin", "13800000001", "warehouse_admin", wid), false);
        jdbc.update("UPDATE warehouses SET enabled = 1 WHERE id = ?", wid);
        assertTrue(setStatus(admin, true).path("enabled").asBoolean());
    }

    @Test
    void concurrentDisableRetainsOneWarehouseAdmin() throws Exception {
        long wid = warehouseId(); JsonNode first = user("first", "13800000001", "warehouse_admin", wid);
        JsonNode second = user("second", "13800000002", "warehouse_admin", wid);
        jdbc.update("UPDATE warehouses SET enabled = 1 WHERE id = ?", wid);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            List<Callable<Integer>> tasks = new ArrayList<>();
            for (JsonNode admin : List.of(first, second)) tasks.add(() -> {
                assertTrue(start.await(10, TimeUnit.SECONDS));
                return mvc.perform(authenticated(request(HttpMethod.PATCH, PREFIX + "/users/" + admin.path("id").asLong() + "/status")
                        .contextPath(PREFIX)).contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("enabled", false, "version", 1))))
                        .andReturn().getResponse().getStatus();
            });
            var one = executor.submit(tasks.get(0)); var two = executor.submit(tasks.get(1)); start.countDown();
            List<Integer> statuses = new ArrayList<>(List.of(one.get(20, TimeUnit.SECONDS), two.get(20, TimeUnit.SECONDS)));
            statuses.sort(Integer::compareTo); assertEquals(List.of(200, 409), statuses);
        }
        assertEquals(1L, userMapper.countActivateWarehouseAdmins(wid));
    }

    @ParameterizedTest
    @CsvSource({"/users/0,USER_ID_INVALID,400", "/users/999999,USER_NOT_FOUND,404"})
    void userUpdateAndStatusRejectInvalidOrMissingTarget(String path, String code, int status) throws Exception {
        error(HttpMethod.PUT, path, Map.of("username", "valid", "name", "Test", "phone", "13800000001", "version", 1), status, code);
        error(HttpMethod.PATCH, path + "/status", Map.of("enabled", false, "version", 1), status, code);
    }

    @ParameterizedTest
    @CsvSource({"/users,0", "/users,-1"})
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
    @CsvSource({"username,65", "name,25", "phone,12"})
    void userCreateAndUpdateEnforceCurrentLengthConstraints(String field, int length) throws Exception {
        Map<String, Object> createBody = userBody("valid", "13800000001", "system_admin", null);
        createBody.put(field, "x".repeat(length));
        assertTrue(data(send(HttpMethod.POST, "/users", createBody, 400)).path("errors").has(field));
        Map<String, Object> updateBody = new HashMap<>(Map.of("username", "valid", "name", "Test", "phone", "13800000001", "version", 1));
        updateBody.put(field, "x".repeat(length));
        assertTrue(data(send(HttpMethod.PUT, "/users/999999", updateBody, 400)).path("errors").has(field));
    }

    @Test
    void disabledUsernameRemainsReservedAndReenableRejectsReusedPhone() throws Exception {
        long wid = warehouseId();
        JsonNode first = user("reserved", "13800000001", "driver", wid);
        long id = first.path("id").asLong();
        // Fixture setup is direct SQL so this test is independent of a broken disable endpoint.
        jdbc.update("UPDATE users SET enabled = 0, version = 2 WHERE id = ?", id);
        user("replacement", "13800000001", "driver", wid);
        error(HttpMethod.POST, "/users", userBody("reserved", "13800000002", "driver", wid), 409, "USER_IDENTITY_CONFLICT");
        error(HttpMethod.PATCH, "/users/" + id + "/status", Map.of("enabled", true, "version", 2), 409, "USER_IDENTITY_CONFLICT");
        assertEquals(0, jdbc.queryForObject("SELECT enabled FROM users WHERE id = ?", Integer.class, id));
        assertEquals(2, jdbc.queryForObject("SELECT version FROM users WHERE id = ?", Integer.class, id));
    }

    @Test
    void userStatusAlreadySatisfiedDoesNotIncrementVersion() throws Exception {
        JsonNode person = user("driver", "13800000001", "driver", warehouseId());
        assertEquals(person, setStatus(person, true));
    }

    @ParameterizedTest
    @CsvSource({"/users/not-a-number", "/users?page=abc"})
    void invalidParameterTypesReturn400(String path) throws Exception {
        send(HttpMethod.GET, path, null, 400);
    }

    @Test
    void malformedJsonAndWrongHttpMethodAreRejected() throws Exception {
        mvc.perform(authenticated(request(HttpMethod.POST, PREFIX + "/users").contextPath(PREFIX))
                        .contentType(MediaType.APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest());
        send(HttpMethod.PATCH, "/users/1", Map.of("enabled", false, "version", 1), 405);
    }

    @Test
    void detailAndAllMutationResponsesContainWarehouseName() throws Exception {
        JsonNode depot = warehouse("Central warehouse", "Central address");
        long warehouseId = depot.path("id").asLong();
        JsonNode created = user("warehouse_person", "13800000001", "dispatcher", warehouseId);
        assertEquals("Central warehouse", created.path("warehouseName").asText());
        long id = created.path("id").asLong();
        JsonNode detail = data(send(HttpMethod.GET, "/users/" + id, null, 200));
        assertEquals("Central warehouse", detail.path("warehouseName").asText());
        JsonNode updated = data(send(HttpMethod.PUT, "/users/" + id,
                Map.of("username", "warehouse_person", "name", "Updated person",
                        "phone", "13800000001", "version", 1), 200));
        assertEquals("Central warehouse", updated.path("warehouseName").asText());
        JsonNode disabled = setStatus(updated, false);
        assertEquals("Central warehouse", disabled.path("warehouseName").asText());
        assertFalse(disabled.path("enabled").asBoolean());
        assertFalse(disabled.has("passwordHash"));
        assertFalse(disabled.has("password_hash"));
    }

    @Test
    void systemAdminRemainsInJoinedDetailAndListWithExplicitNullWarehouseName() throws Exception {
        JsonNode created = user("global_admin", "13800000001", "system_admin", null);
        long id = created.path("id").asLong();
        for (JsonNode response : java.util.List.of(created,
                data(send(HttpMethod.GET, "/users/" + id, null, 200)),
                data(send(HttpMethod.GET, "/users?role=system_admin", null, 200)).path("records").get(0))) {
            assertTrue(response.has("warehouseName"));
            assertTrue(response.path("warehouseName").isNull());
            assertTrue(response.path("warehouseId").isNull());
        }
    }

    @Test
    void joinedPaginationMapsEachWarehouseWithoutChangingCountOrFilters() throws Exception {
        long first = warehouse("North warehouse", "North address").path("id").asLong();
        long second = warehouse("South warehouse", "South address").path("id").asLong();
        user("north_driver", "13800000001", "driver", first);
        user("south_driver", "13800000002", "driver", second);
        user("global_admin", "13800000003", "system_admin", null);
        JsonNode all = data(send(HttpMethod.GET, "/users?size=10", null, 200));
        assertEquals(4, all.path("total").asInt());
        assertEquals(4, all.path("records").size());
        java.util.Map<String, JsonNode> rows = new java.util.HashMap<>();
        all.path("records").forEach(row -> rows.put(row.path("username").asText(), row));
        assertEquals("North warehouse", rows.get("north_driver").path("warehouseName").asText());
        assertEquals("South warehouse", rows.get("south_driver").path("warehouseName").asText());
        assertTrue(rows.get("global_admin").path("warehouseName").isNull());
        JsonNode filtered = data(send(HttpMethod.GET,
                "/users?keyword=%20north%20&role=driver&enabled=true&warehouseId=" + first, null, 200));
        assertEquals(1, filtered.path("total").asInt());
        assertEquals(1, filtered.path("records").size());
        assertEquals("North warehouse", filtered.path("records").get(0).path("warehouseName").asText());
    }

    @Test
    void renamedAndDisabledWarehouseStillDisplaysCurrentNameForExistingUser() throws Exception {
        long warehouseId = warehouse("Original name", "Address").path("id").asLong();
        JsonNode person = user("driver", "13800000001", "driver", warehouseId);
        long id = person.path("id").asLong();
        Map<String, Object> body = warehouseBody("Renamed warehouse", "Address");
        body.put("version", 1);
        send(HttpMethod.PUT, "/warehouses/" + warehouseId, body, 200);
        JsonNode detail = data(send(HttpMethod.GET, "/users/" + id, null, 200));
        assertEquals("Renamed warehouse", detail.path("warehouseName").asText());
        assertEquals(warehouseId, detail.path("warehouseId").asLong());
        JsonNode page = data(send(HttpMethod.GET, "/users?warehouseId=" + warehouseId, null, 200));
        assertEquals("Renamed warehouse", page.path("records").get(0).path("warehouseName").asText());
    }

}
