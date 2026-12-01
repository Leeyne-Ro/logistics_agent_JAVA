package com.leeyne.logistics.integration;

import com.leeyne.logistics.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real controllers, validation, services, MyBatis and Flyway against disposable MySQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class MySqlIntegrationSupport {
    protected static final String PREFIX = "/api/v1";
    protected static final ObjectMapper JSON = new ObjectMapper();

    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.11")
            .withDatabaseName("logistics_test")
            .withUsername("test")
            .withPassword("test-only-password")
            .withCommand("--default-time-zone=+00:00");

    // One container per test JVM; Ryuk cleans it on JVM exit.
    static { MYSQL.start(); }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.flyway.url", MYSQL::getJdbcUrl);
        registry.add("spring.flyway.user", MYSQL::getUsername);
        registry.add("spring.flyway.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired UserMapper userMapper;

    protected ApiClient operator;
    protected static final long OPERATOR_ID = 1L;

    protected static class ApiClient {
        MockHttpSession session;
        String header;
        String token;
    }

    protected MockHttpServletRequestBuilder authenticated(MockHttpServletRequestBuilder builder) {
        return builder.session(operator.session).header(operator.header, operator.token);
    }

    protected MvcResult call(ApiClient client, HttpMethod method, String path, Object body, int expected) throws Exception {
        var builder = request(method, java.net.URI.create(PREFIX + path)).contextPath(PREFIX)
                .header("Accept-Language", "en");
        if (client != null) {
            if (client.session != null && !client.session.isInvalid()) {
                String sessionId = client.session.getId();
                builder.session(client.session).cookie(new jakarta.servlet.http.Cookie("JSESSIONID", sessionId))
                        .with(request -> {
                            request.setRequestedSessionId(sessionId);
                            request.setRequestedSessionIdValid(true);
                            request.setRequestedSessionIdFromCookie(true);
                            return request;
                        });
            }
            if (client.token != null) builder.header(client.header, client.token);
        }
        if (body != null) builder.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        return mvc.perform(builder).andExpect(status().is(expected)).andReturn();
    }

    protected void refreshCsrf(ApiClient client) throws Exception {
        var builder = request(HttpMethod.GET, PREFIX + "/auth/csrf").contextPath(PREFIX);
        if (client.session != null && !client.session.isInvalid()) builder.session(client.session);
        MvcResult result = mvc.perform(builder).andExpect(status().isOk()).andReturn();
        client.session = (MockHttpSession) result.getRequest().getSession(false);
        client.header = data(result).path("headerName").asText();
        client.token = data(result).path("token").asText();
    }

    protected ApiClient login(String username, String password) throws Exception {
        ApiClient client = new ApiClient();
        refreshCsrf(client);
        MvcResult result = call(client, HttpMethod.POST, "/auth/login",
                Map.of("username", username, "password", password), 200);
        client.session = (MockHttpSession) result.getRequest().getSession(false);
        refreshCsrf(client);
        return client;
    }

    @BeforeEach
    void clearFixtures() throws Exception {
        // Fails before any delete unless connected to the disposable test database.
        assertEquals("logistics_test", jdbc.queryForObject("SELECT DATABASE()", String.class));
        jdbc.update("DELETE FROM route_stops");
        jdbc.update("DELETE FROM routes");
        jdbc.update("DELETE FROM dispatch_batches");
        jdbc.update("DELETE FROM planning_job_results");
        jdbc.update("DELETE FROM planning_jobs");
        jdbc.update("DELETE FROM operation_logs");
        jdbc.update("DELETE FROM delivery_tasks");
        jdbc.update("DELETE FROM stores");
        jdbc.update("DELETE FROM vehicles");
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM warehouses");
        jdbc.update("INSERT INTO users (id,username,name,phone,password_hash,role,enabled) VALUES (?,?,?,?,?,'system_admin',1)",
                OPERATOR_ID, "fixture_operator", "Fixture Operator", "13999999999", encoder.encode("Operator123"));
        operator = login("fixture_operator", "Operator123");
    }

    protected <T> T asOperator(java.util.concurrent.Callable<T> action) throws Exception {
        var context = (org.springframework.security.core.context.SecurityContext)
                operator.session.getAttribute("SPRING_SECURITY_CONTEXT");
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
        try { return action.call(); }
        finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
    }

    protected MvcResult send(HttpMethod method, String path, Object body, int status) throws Exception {
        return call(operator, method, path, body, status);
    }

    protected JsonNode data(MvcResult result) {
        return JSON.readTree(result.getResponse().getContentAsByteArray());
    }

    protected void error(HttpMethod method, String path, Object body, int status, String code) throws Exception {
        assertEquals(code, data(send(method, path, body, status)).path("errorCode").asText());
    }

    protected Map<String, Object> warehouseBody(String name, String address) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name); body.put("address", address);
        body.put("longitude", 119.2964940); body.put("latitude", 26.0745080);
        body.put("remark", "test fixture");
        return body;
    }

    protected JsonNode warehouse(String name, String address) throws Exception {
        return data(send(HttpMethod.POST, "/warehouses", warehouseBody(name, address), 201));
    }

    protected Map<String, Object> userBody(String username, String phone, String role, Long warehouseId) {
        Map<String, Object> body = new HashMap<>();
        body.put("username", username); body.put("name", "Test Person"); body.put("phone", phone);
        body.put("role", role); body.put("warehouseId", warehouseId);
        return body;
    }

    protected JsonNode user(String username, String phone, String role, Long warehouseId) throws Exception {
        return data(send(HttpMethod.POST, "/users", userBody(username, phone, role, warehouseId), 201));
    }

    protected JsonNode setStatus(JsonNode user, boolean enabled) throws Exception {
        return data(send(HttpMethod.PATCH, "/users/" + user.path("id").asLong() + "/status",
                Map.of("enabled", enabled, "version", user.path("version").asInt()), 200));
    }

    protected long warehouseId() throws Exception {
        return warehouse("Warehouse", "Address").path("id").asLong();
    }

}
