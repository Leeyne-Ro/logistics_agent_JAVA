package com.leeyne.logistics.integration;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Module-specific HTTP/SQL integration tests. */
class InfrastructureIntegrationTest extends MySqlIntegrationSupport {
    @Test
    void migrationsCreateAllBusinessTablesOnAnEmptyDatabase() {
        assertEquals(List.of("V001__create_warehouses.sql", "V002__create_users.sql", "V003__create_vehicles.sql", "V004__create_stores.sql", "V005__create_delivery_tasks.sql", "V006__add_user_auth_version.sql", "V007__create_operation_logs.sql", "V008__create_planning_jobs.sql", "V009__create_planning_job_results.sql", "V010__create_dispatch_batches.sql", "V011__create_routes.sql", "V012__create_route_stops.sql", "V013__add_planning_result_map_snapshot.sql"),
                jdbc.queryForList("SELECT script FROM flyway_schema_history WHERE type = 'SQL' AND success = 1 ORDER BY installed_rank", String.class));
        assertEquals(11L, jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name IN ('warehouses','users','vehicles','stores','delivery_tasks','operation_logs','planning_jobs','planning_job_results','dispatch_batches','routes','route_stops')", Long.class));
        assertEquals(0L, jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.referential_constraints WHERE constraint_schema = DATABASE()", Long.class));
        assertEquals(0L, jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE type = 'BASELINE'", Long.class));
    }

    @Test
    void databaseCheckExecutesRealSql() throws Exception {
        assertEquals(1, data(send(HttpMethod.GET, "/db-check", null, 200)).path("result").asInt());
    }

    @Test
    void openApiAndSwaggerRoutesAreAvailable() throws Exception {
        JsonNode spec = data(send(HttpMethod.GET, "/v3/api-docs", null, 200));
        for (String path : List.of("/warehouses", "/warehouses/{id}", "/warehouses/{id}/status",
                "/users", "/users/{id}", "/users/{id}/status",
                "/vehicles", "/vehicles/{id}", "/vehicles/{id}/status")) {
            assertTrue(spec.path("paths").has(path), "Missing OpenAPI path: " + path);
        }
        assertTrue(spec.path("paths").path("/vehicles").has("post"));
        assertTrue(spec.path("paths").path("/vehicles/{id}").has("put"));
        assertTrue(spec.path("paths").path("/vehicles/{id}/status").has("patch"));
        mvc.perform(authenticated(request(HttpMethod.GET, PREFIX + "/swagger-ui.html").contextPath(PREFIX)))
                .andExpect(status().is3xxRedirection());
        send(HttpMethod.GET, "/swagger-ui/index.html", null, 200);
    }

    @Test
    void businessAndValidationMessagesUseRequestedLanguage() throws Exception {
        mvc.perform(authenticated(request(HttpMethod.GET, PREFIX + "/warehouses/999999").contextPath(PREFIX))
                        .header("Accept-Language", "zh-CN"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.detail").value("仓库不存在"));
        assertEquals("Warehouse not found", data(send(HttpMethod.GET, "/warehouses/999999", null, 404)).path("detail").asText());
        Map<String, Object> body = warehouseBody("", "Address");
        assertEquals("Warehouse name is required", data(send(HttpMethod.POST, "/warehouses", body, 400))
                .path("errors").path("name").asText());
        mvc.perform(authenticated(request(HttpMethod.POST, PREFIX + "/warehouses").contextPath(PREFIX))
                        .header("Accept-Language", "zh-CN").contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.name").value("仓库名称不能为空"));
    }

}
