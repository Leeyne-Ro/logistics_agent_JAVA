package com.leeyne.logistics.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class AuthApiIntegrationTest extends MySqlIntegrationSupport {
    @ParameterizedTest
    @ValueSource(strings={"/auth/me", "/users", "/warehouses", "/vehicles", "/stores", "/v3/api-docs", "/swagger-ui/index.html"})
    void anonymousReadsRequireLogin(String path) throws Exception {
        assertEquals("AUTHENTICATION_REQUIRED", data(call(null, HttpMethod.GET, path, null, 401)).path("errorCode").asText());
    }

    @Test void loginRequiresCsrfBoundToTheSameSession() throws Exception {
        assertEquals("CSRF_INVALID", data(call(null, HttpMethod.POST, "/auth/login",
                Map.of("username","fixture_operator","password","Operator123"),403)).path("errorCode").asText());
        ApiClient a=new ApiClient(), b=new ApiClient(); refreshCsrf(a); refreshCsrf(b);
        a.token=b.token;
        assertEquals("CSRF_INVALID",data(call(a,HttpMethod.POST,"/auth/login",
                Map.of("username","fixture_operator","password","Operator123"),403)).path("errorCode").asText());
    }

    @Test void loginRotatesSessionAndCsrfAndReturnsOnlySafeFields() throws Exception {
        ApiClient c=new ApiClient(); refreshCsrf(c);
        String oldId=c.session.getId(), oldToken=c.token;
        var result=call(c,HttpMethod.POST,"/auth/login",Map.of("username"," FIXTURE_OPERATOR ","password","Operator123"),200);
        var body=data(result);
        assertEquals("fixture_operator",body.path("username").asText());
        assertFalse(body.has("password")); assertFalse(body.has("passwordHash")); assertFalse(body.has("authVersion"));
        assertNotEquals(oldId,c.session.getId());
        // The login token must not authorize a later state-changing request.
        assertEquals("CSRF_INVALID",data(call(c,HttpMethod.POST,"/auth/logout",null,403)).path("errorCode").asText());
        refreshCsrf(c); assertNotEquals(oldToken,c.token);
        call(c,HttpMethod.GET,"/auth/me",null,200);
        call(c,HttpMethod.POST,"/auth/logout",null,204);
        assertTrue(c.session.isInvalid());
        call(c,HttpMethod.GET,"/auth/me",null,401);
    }

    @ParameterizedTest
    @CsvSource({"fixture_operator,wrong-password", "unknown,Operator123", "disabled,123456"})
    void rejectedCredentialsReturnTheSameBusinessError(String username,String password) throws Exception {
        var disabled=user("disabled","13800000001","driver",warehouseId()); setStatus(disabled,false);
        ApiClient c=new ApiClient(); refreshCsrf(c);
        var response=data(call(c,HttpMethod.POST,"/auth/login",Map.of("username",username,"password",password),401));
        assertEquals("LOGIN_FAILED",response.path("errorCode").asText());
        assertEquals("Sign-in failed. Check your credentials and account status",response.path("detail").asText());
        call(c,HttpMethod.GET,"/auth/me",null,401);
    }

    @Test void passwordChangeUpdatesHashAndVersionsAndInvalidatesAllSessions() throws Exception {
        var u=user("driver","13800000001","driver",warehouseId()); long id=u.path("id").asLong();
        ApiClient a=login("driver","123456"), b=login("driver","123456");
        call(a,HttpMethod.PUT,"/auth/password",Map.of("oldPassword","123456","newPassword","NewPassword123","confirmPassword","NewPassword123"),204);
        String hash=jdbc.queryForObject("SELECT password_hash FROM users WHERE id=?",String.class,id);
        assertTrue(encoder.matches("NewPassword123",hash)); assertFalse(encoder.matches("123456",hash));
        assertEquals(2,jdbc.queryForObject("SELECT version FROM users WHERE id=?",Integer.class,id));
        assertEquals(2,jdbc.queryForObject("SELECT auth_version FROM users WHERE id=?",Integer.class,id));
        call(a,HttpMethod.GET,"/auth/me",null,401); call(b,HttpMethod.GET,"/auth/me",null,401);
        ApiClient failed=new ApiClient(); refreshCsrf(failed);
        call(failed,HttpMethod.POST,"/auth/login",Map.of("username","driver","password","123456"),401);
        call(login("driver","NewPassword123"),HttpMethod.GET,"/auth/me",null,200);
    }

    @ParameterizedTest
    @CsvSource({"wrong-password,NewPassword123,NewPassword123,PASSWORD_OLD_INCORRECT", "123456,NewPassword123,Different123,PASSWORD_CONFIRM_MISMATCH", "123456,123456,123456,PASSWORD_UNCHANGED"})
    void passwordValidationNeverChangesStoredCredentials(String old,String next,String confirm,String code) throws Exception {
        var u=user("driver","13800000001","driver",warehouseId()); long id=u.path("id").asLong();
        ApiClient c=login("driver","123456");
        assertEquals(code,data(call(c,HttpMethod.PUT,"/auth/password",Map.of("oldPassword",old,"newPassword",next,"confirmPassword",confirm),400)).path("errorCode").asText());
        assertTrue(encoder.matches("123456",jdbc.queryForObject("SELECT password_hash FROM users WHERE id=?",String.class,id)));
        assertEquals(1,jdbc.queryForObject("SELECT auth_version FROM users WHERE id=?",Integer.class,id));
        call(c,HttpMethod.GET,"/auth/me",null,200);
    }

    @Test void utf8ByteLimitIsCheckedBeforeEncoding() throws Exception {
        var u=user("driver","13800000001","driver",warehouseId()); ApiClient c=login("driver","123456");
        String password="密".repeat(25);
        assertEquals("PASSWORD_TOO_LONG",data(call(c,HttpMethod.PUT,"/auth/password",Map.of("oldPassword","123456","newPassword",password,"confirmPassword",password),400)).path("errorCode").asText());
        assertEquals(1,jdbc.queryForObject("SELECT auth_version FROM users WHERE id=?",Integer.class,u.path("id").asLong()));
    }

    @ParameterizedTest @ValueSource(strings={"oldPassword","newPassword","confirmPassword"})
    void passwordFieldsAreRequired(String field) throws Exception {
        var body=new java.util.HashMap<>(Map.of("oldPassword","Operator123","newPassword","NewPassword123","confirmPassword","NewPassword123"));
        body.remove(field);
        assertTrue(data(call(operator,HttpMethod.PUT,"/auth/password",body,400)).path("errors").has(field));
    }

    @Test void disablingThenReenablingDoesNotRestoreAnOldSession() throws Exception {
        var u=user("driver","13800000001","driver",warehouseId()); ApiClient c=login("driver","123456");
        var disabled=setStatus(u,false); setStatus(disabled,true);
        assertEquals("AUTHENTICATION_REQUIRED",data(call(c,HttpMethod.GET,"/auth/me",null,401)).path("errorCode").asText());
        call(login("driver","123456"),HttpMethod.GET,"/auth/me",null,200);
    }

    @Test void ordinaryProfileChangesPreserveSessionButUsernameChangesInvalidateIt() throws Exception {
        var u=user("driver","13800000001","driver",warehouseId()); long id=u.path("id").asLong();
        ApiClient c=login("driver","123456");
        send(HttpMethod.PUT,"/users/"+id,Map.of("username","driver","name","New name","phone","13800000002","version",1),200);
        assertEquals("New name",data(call(c,HttpMethod.GET,"/auth/me",null,200)).path("name").asText());
        assertEquals(1,jdbc.queryForObject("SELECT auth_version FROM users WHERE id=?",Integer.class,id));
        send(HttpMethod.PUT,"/users/"+id,Map.of("username","renamed","name","New name","phone","13800000002","version",2),200);
        call(c,HttpMethod.GET,"/auth/me",null,401);
        call(login("renamed","123456"),HttpMethod.GET,"/auth/me",null,200);
    }

    @Test void aDriverCanUpdateTheirOwnProfileThroughTheSessionEndpoint() throws Exception {
        var driver = user("driver", "13800000001", "driver", warehouseId());
        ApiClient client = login("driver", "123456");
        var profile = Map.of("username", "driver", "name", "Updated driver",
                "phone", "13800000002", "version", 1);
        String csrf = client.token;
        client.token = null;
        call(client, HttpMethod.PUT, "/auth/me", profile, 403);
        client.token = csrf;
        call(client, HttpMethod.PUT, "/users/" + driver.path("id").asLong(), profile, 403);

        var updated = data(call(client, HttpMethod.PUT, "/auth/me", profile, 200));
        assertEquals(driver.path("id").asLong(), updated.path("id").asLong());
        assertEquals("driver", updated.path("role").asText());
        assertEquals("Updated driver", updated.path("name").asText());
        assertEquals("13800000002", updated.path("phone").asText());
        assertEquals(2, updated.path("version").asInt());
        assertEquals(updated, data(call(client, HttpMethod.GET, "/auth/me", null, 200)));
        call(client, HttpMethod.PUT, "/auth/me", profile, 409);

        call(client, HttpMethod.PUT, "/auth/me", Map.of("username", "renamed",
                "name", "Updated driver", "phone", "13800000002", "version", 2), 200);
        call(client, HttpMethod.GET, "/auth/me", null, 401);
    }

    @Test void authenticatedWritesRequireCsrfAndSecurityMessagesSupportBothLanguages() throws Exception {
        var builder=org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .request(HttpMethod.POST,PREFIX+"/warehouses").contextPath(PREFIX).session(operator.session)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(warehouseBody("A","B")))
                .header("Accept-Language","zh-CN");
        var result=mvc.perform(builder).andReturn(); assertEquals(403,result.getResponse().getStatus());
        assertEquals("请求安全凭证无效，请刷新后重试",data(result).path("detail").asText());
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM warehouses",Integer.class));
        assertEquals("Please sign in first",data(call(null,HttpMethod.GET,"/auth/me",null,401)).path("detail").asText());
    }
}
