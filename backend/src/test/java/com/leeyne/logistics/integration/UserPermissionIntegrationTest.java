package com.leeyne.logistics.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class UserPermissionIntegrationTest extends MySqlIntegrationSupport {
    @ParameterizedTest @ValueSource(strings={"dispatcher","driver"})
    void operationalRolesCanReadSelfButCannotManageBasicData(String role) throws Exception {
        long wid=warehouseId(); var u=user(role,"13800000001",role,wid); var c=login(role,"123456");
        assertEquals(u.path("id"),data(call(c,HttpMethod.GET,"/auth/me",null,200)).path("id"));
        for(String path:java.util.List.of("/users","/users/"+u.path("id").asLong(),"/vehicles","/stores","/warehouses","/db-check"))
            assertEquals("ACCESS_DENIED",data(call(c,HttpMethod.GET,path,null,403)).path("errorCode").asText());
        call(c,HttpMethod.POST,"/users",userBody("forbidden","13800000002","driver",wid),403);
        call(c,HttpMethod.POST,"/users/"+u.path("id").asLong()+"/password/reset",Map.of("version",1),403);
    }

    @Test void warehouseAdminListAndDetailAreLimitedToOwnWarehouse() throws Exception {
        long a=warehouseId(),b=warehouse("B","B address").path("id").asLong();
        user("manager","13800000001","warehouse_admin",a);
        var own=user("own","13800000002","driver",a); var other=user("other","13800000003","driver",b);
        var c=login("manager","123456"); var page=data(call(c,HttpMethod.GET,"/users",null,200));
        assertEquals(2,page.path("total").asInt());
        page.path("records").forEach(row->assertEquals(a,row.path("warehouseId").asLong()));
        call(c,HttpMethod.GET,"/users?warehouseId="+b,null,403);
        call(c,HttpMethod.GET,"/users/"+own.path("id").asLong(),null,200);
        call(c,HttpMethod.GET,"/users/"+other.path("id").asLong(),null,403);
        call(c,HttpMethod.GET,"/users/"+OPERATOR_ID,null,403);
        call(c,HttpMethod.GET,"/warehouses",null,403); call(c,HttpMethod.GET,"/stores",null,200);
    }

    @ParameterizedTest @ValueSource(strings={"warehouse_admin","dispatcher","driver"})
    void warehouseAdminCreatesOnlyOwnWarehouseUsers(String role) throws Exception {
        long a=warehouseId(),b=warehouse("B","B address").path("id").asLong();
        user("manager","13800000001","warehouse_admin",a); var c=login("manager","123456");
        var saved=data(call(c,HttpMethod.POST,"/users",userBody("created","13800000002",role,null),201));
        assertEquals(a,saved.path("warehouseId").asLong());
        call(c,HttpMethod.POST,"/users",userBody("cross","13800000003",role,b),403);
        call(c,HttpMethod.POST,"/users",userBody("elevated","13800000003","system_admin",null),403);
        assertNull(userMapper.getUserByUsername("cross")); assertNull(userMapper.getUserByUsername("elevated"));
    }

    @Test void warehouseAdminCannotMutateOrResetCrossWarehouseUsers() throws Exception {
        long a=warehouseId(),b=warehouse("B","B address").path("id").asLong();
        user("manager","13800000001","warehouse_admin",a); var other=user("other","13800000002","driver",b);
        long id=other.path("id").asLong(); var c=login("manager","123456");
        call(c,HttpMethod.PUT,"/users/"+id,Map.of("username","changed","name","Changed","phone","13800000003","version",1),403);
        call(c,HttpMethod.PATCH,"/users/"+id+"/status",Map.of("enabled",false,"version",1),403);
        call(c,HttpMethod.POST,"/users/"+id+"/password/reset",Map.of("version",1),403);
        var current=userMapper.getUserById(id); assertEquals("other",current.getUsername());
        assertTrue(current.getEnabled()); assertEquals(1,current.getVersion()); assertEquals(1,current.getAuthVersion());
    }

    @Test void passwordResetUsesDefaultHashAndInvalidatesTargetSessions() throws Exception {
        long a=warehouseId(); user("manager","13800000001","warehouse_admin",a);
        var u=user("driver","13800000002","driver",a); long id=u.path("id").asLong();
        var target=login("driver","123456");
        call(target,HttpMethod.PUT,"/auth/password",Map.of("oldPassword","123456","newPassword","Changed123","confirmPassword","Changed123"),204);
        target=login("driver","Changed123"); var manager=login("manager","123456");
        call(manager,HttpMethod.POST,"/users/"+id+"/password/reset",Map.of("version",1),409);
        call(manager,HttpMethod.POST,"/users/"+id+"/password/reset",Map.of("version",2),204);
        var current=userMapper.getUserById(id); assertEquals(3,current.getVersion()); assertEquals(3,current.getAuthVersion());
        assertTrue(encoder.matches("123456",current.getPasswordHash()));
        call(target,HttpMethod.GET,"/auth/me",null,401); call(login("driver","123456"),HttpMethod.GET,"/auth/me",null,200);
    }

    @Test void administratorsCannotDisableOrResetThemselves() throws Exception {
        call(operator,HttpMethod.PATCH,"/users/"+OPERATOR_ID+"/status",Map.of("enabled",false,"version",1),403);
        call(operator,HttpMethod.POST,"/users/"+OPERATOR_ID+"/password/reset",Map.of("version",1),403);
        long a=warehouseId(); var u=user("manager","13800000001","warehouse_admin",a); var c=login("manager","123456");
        call(c,HttpMethod.PATCH,"/users/"+u.path("id").asLong()+"/status",Map.of("enabled",false,"version",1),403);
        call(c,HttpMethod.POST,"/users/"+u.path("id").asLong()+"/password/reset",Map.of("version",1),403);
    }

    @Test void resetRejectsInvalidMissingAndStaleInput() throws Exception {
        call(operator,HttpMethod.POST,"/users/0/password/reset",Map.of("version",1),400);
        call(operator,HttpMethod.POST,"/users/999999/password/reset",Map.of("version",1),404);
        call(operator,HttpMethod.POST,"/users/999999/password/reset",Map.of(),400);
        call(operator,HttpMethod.POST,"/users/999999/password/reset",Map.of("version",0),400);
    }
}
