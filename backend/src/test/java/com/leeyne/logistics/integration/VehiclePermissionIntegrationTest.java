package com.leeyne.logistics.integration;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class VehiclePermissionIntegrationTest extends MySqlIntegrationSupport {
    private Map<String,Object> body(String plate,Long wid) {
        Map<String,Object> b=new HashMap<>(); b.put("plateNumber",plate); b.put("warehouseId",wid);
        b.put("capacityWeightKg",1000); b.put("capacityVolumeM3",10); return b;
    }

    @Test void warehouseAdminListDetailAndMutationsCannotCrossWarehouse() throws Exception {
        long a=warehouseId(),b=warehouse("B","B address").path("id").asLong();
        user("manager","13800000001","warehouse_admin",a);
        var own=data(send(HttpMethod.POST,"/vehicles",body("OWN123",a),201));
        var other=data(send(HttpMethod.POST,"/vehicles",body("OTHER123",b),201));
        long id=other.path("id").asLong(); var c=login("manager","123456");
        var page=data(call(c,HttpMethod.GET,"/vehicles",null,200)); assertEquals(1,page.path("total").asInt());
        assertEquals(own.path("id"),page.path("records").get(0).path("id"));
        call(c,HttpMethod.GET,"/vehicles?warehouseId="+b,null,403);
        call(c,HttpMethod.GET,"/vehicles/"+id,null,403);
        call(c,HttpMethod.GET,"/vehicles/"+own.path("id").asLong(),null,200);
        var update=body("CHANGED",b); update.put("version",1);
        call(c,HttpMethod.PUT,"/vehicles/"+id,update,403);
        call(c,HttpMethod.PATCH,"/vehicles/"+id+"/status",Map.of("enabled",true,"version",1),403);
        assertEquals("OTHER123",jdbc.queryForObject("SELECT plate_number FROM vehicles WHERE id=?",String.class,id));
        assertEquals(1,jdbc.queryForObject("SELECT version FROM vehicles WHERE id=?",Integer.class,id));
    }

    @Test void warehouseAdminCreationUsesOwnWarehouseAndRejectsOtherWarehouse() throws Exception {
        long a=warehouseId(),b=warehouse("B","B address").path("id").asLong();
        user("manager","13800000001","warehouse_admin",a); var c=login("manager","123456");
        assertEquals(a,data(call(c,HttpMethod.POST,"/vehicles",body("AUTO123",null),201)).path("warehouseId").asLong());
        assertEquals(a,data(call(c,HttpMethod.POST,"/vehicles",body("OWN123",a),201)).path("warehouseId").asLong());
        call(c,HttpMethod.POST,"/vehicles",body("CROSS123",b),403);
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM vehicles WHERE plate_number='CROSS123'",Integer.class));
    }

    @Test void systemAdminMustChooseWarehouse() throws Exception {
        call(operator,HttpMethod.POST,"/vehicles",body("TEST123",null),400);
        call(operator,HttpMethod.POST,"/vehicles",body("TEST123",999999L),404);
    }

    @Test void warehouseAdminCanUpdateAndEnableOwnVehicle() throws Exception {
        long a=warehouseId(); user("manager","13800000001","warehouse_admin",a); var c=login("manager","123456");
        var v=data(call(c,HttpMethod.POST,"/vehicles",body("OLD123",null),201)); long id=v.path("id").asLong();
        var update=body("NEW123",a); update.put("version",1);
        var after=data(call(c,HttpMethod.PUT,"/vehicles/"+id,update,200)); assertEquals(2,after.path("version").asInt());
        var status=data(call(c,HttpMethod.PATCH,"/vehicles/"+id+"/status",Map.of("enabled",false,"version",2),200));
        assertFalse(status.path("enabled").asBoolean()); assertEquals(3,status.path("version").asInt());
    }
}
