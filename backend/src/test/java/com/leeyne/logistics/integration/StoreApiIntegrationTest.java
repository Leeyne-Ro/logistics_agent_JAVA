package com.leeyne.logistics.integration;

import com.leeyne.logistics.mapper.StoreMapper;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.anyLong;

class StoreApiIntegrationTest extends MySqlIntegrationSupport {
    @MockitoSpyBean StoreMapper storeMapper;
    private Map<String,Object> body(String name,String address) {
        var b=new HashMap<String,Object>();b.put("name",name);b.put("address",address);
        b.put("longitude",119.2964940);b.put("latitude",26.0745080);b.put("remark","original remark");
        b.put("defaultReceiveStart","09:00:00");b.put("defaultReceiveEnd","10:00:00");
        b.put("defaultServiceDurationSeconds",900);return b;
    }
    private JsonNode store(String name,String address) throws Exception {
        return data(send(HttpMethod.POST,"/stores",body(name,address),201));
    }
    @Test void createAndDetailReturnDisplayCodeDefaultsAndReceivingRequirements() throws Exception {
        JsonNode created=store(" Main "," Address ");long id=created.path("id").asLong();
        assertEquals("Main",created.path("name").asText());assertEquals("Address",created.path("address").asText());
        assertEquals("FAFUST10389085405%04d".formatted(id),created.path("displayCode").asText());
        assertTrue(created.path("enabled").asBoolean());assertEquals(1,created.path("version").asInt());
        assertEquals(java.time.LocalTime.of(9,0),java.time.LocalTime.parse(created.path("defaultReceiveStart").asText()));
        assertEquals(900,created.path("defaultServiceDurationSeconds").asInt());
        assertTrue(created.hasNonNull("createdAt"));assertTrue(created.hasNonNull("updatedAt"));
        assertEquals(created,data(send(HttpMethod.GET,"/stores/"+id,null,200)));
    }
    @Test void omittedDefaultsRemainNullAndExactWindowFitIsAccepted() throws Exception {
        var b=body("No defaults","A");b.put("defaultReceiveStart",null);b.put("defaultReceiveEnd",null);b.put("defaultServiceDurationSeconds",null);
        JsonNode none=data(send(HttpMethod.POST,"/stores",b,201));
        assertTrue(none.path("defaultReceiveStart").isNull());assertTrue(none.path("defaultServiceDurationSeconds").isNull());
        b=body("Exact fit","B");b.put("defaultServiceDurationSeconds",3600);
        assertEquals(3600,data(send(HttpMethod.POST,"/stores",b,201)).path("defaultServiceDurationSeconds").asInt());
    }
    @ParameterizedTest
    @CsvSource({"NULL,10:00:00,STORE_RECEIVE_WINDOW_INVALID","09:00:00,NULL,STORE_RECEIVE_WINDOW_INVALID",
            "09:00:00,09:00:00,STORE_RECEIVE_WINDOW_INVALID","10:00:00,09:00:00,STORE_RECEIVE_WINDOW_INVALID"})
    void invalidWindowIsRejected(String start,String end,String code) throws Exception {
        var b=body("Store","Address");b.put("defaultReceiveStart",start.equals("NULL")?null:start);b.put("defaultReceiveEnd",end.equals("NULL")?null:end);
        error(HttpMethod.POST,"/stores",b,400,code);
        assertEquals(0L,jdbc.queryForObject("SELECT COUNT(*) FROM stores",Long.class));
    }
    @Test void serviceDurationCannotExceedWindow() throws Exception {
        var b=body("Store","Address");b.put("defaultServiceDurationSeconds",3601);
        error(HttpMethod.POST,"/stores",b,400,"STORE_SERVICE_DURATION_EXCEEDS_WINDOW");
    }
    @ParameterizedTest
    @CsvSource({"longitude,181","latitude,-91","defaultServiceDurationSeconds,-1"})
    void invalidNumericFieldsReturn400(String field,String value) throws Exception {
        var b=body("Store","Address");b.put(field,new java.math.BigDecimal(value));
        assertTrue(data(send(HttpMethod.POST,"/stores",b,400)).path("errors").has(field));
    }
    @Test void disabledStoreStillParticipatesInLocationDeduplication() throws Exception {
        long id=store("One","Address").path("id").asLong();
        send(HttpMethod.PATCH,"/stores/"+id+"/status",Map.of("enabled",false,"version",1),200);
        error(HttpMethod.POST,"/stores",body("Two"," Address "),409,"STORE_LOCATION_DUPLICATE");
        assertEquals(1L,jdbc.queryForObject("SELECT COUNT(*) FROM stores",Long.class));
    }
    @ParameterizedTest
    @CsvSource({"/stores/0,400,STORE_ID_INVALID","/stores/999999,404,STORE_NOT_FOUND",
            "/stores?page=0,400,PAGE_NUMBER_INVALID","/stores?size=101,400,PAGE_SIZE_INVALID"})
    void queryRejectsInvalidArguments(String path,int status,String code) throws Exception { error(HttpMethod.GET,path,null,status,code); }
    @Test void listFiltersAndCountUseSameNormalizedName() throws Exception {
        store("Alpha","A");long second=store("Beta","B").path("id").asLong();
        send(HttpMethod.PATCH,"/stores/"+second+"/status",Map.of("enabled",false,"version",1),200);
        JsonNode filtered=data(send(HttpMethod.GET,"/stores?name=%20Alpha%20&enabled=true",null,200));
        assertEquals(1,filtered.path("total").asInt());assertEquals(1,filtered.path("records").size());
        JsonNode page=data(send(HttpMethod.GET,"/stores?page=2&size=1",null,200));
        assertEquals(2,page.path("total").asInt());assertEquals(2,page.path("totalPages").asInt());assertEquals(1,page.path("records").size());
        assertEquals(1,data(send(HttpMethod.GET,"/stores?enabled=false",null,200)).path("total").asInt());
    }
    @Test void updatePersistsRemarkAndDefaultsAndRejectsOldVersion() throws Exception {
        JsonNode before=store("Old","Address");long id=before.path("id").asLong();
        var b=body("New name","Address");b.put("remark","Updated remark");b.put("defaultReceiveStart","11:00:00");b.put("defaultReceiveEnd","12:00:00");b.put("version",1);
        JsonNode updated=data(send(HttpMethod.PUT,"/stores/"+id,b,200));
        assertEquals("New name",updated.path("name").asText());assertEquals("Updated remark",updated.path("remark").asText());
        assertEquals(2,updated.path("version").asInt());assertEquals(before.path("createdAt"),updated.path("createdAt"));
        assertEquals(before.path("displayCode"),updated.path("displayCode"));
        assertEquals(java.time.LocalTime.of(11,0),java.time.LocalTime.parse(updated.path("defaultReceiveStart").asText()));
        error(HttpMethod.PUT,"/stores/"+id,b,409,"DATA_VERSION_CONFLICT");
    }
    @Test void updateCanClearOptionalDefaultsAndRemark() throws Exception {
        long id=store("Store","Address").path("id").asLong();var b=body("Store","Address");
        b.put("version",1);b.put("defaultReceiveStart",null);b.put("defaultReceiveEnd",null);b.put("defaultServiceDurationSeconds",null);b.put("remark",null);
        JsonNode cleared=data(send(HttpMethod.PUT,"/stores/"+id,b,200));
        assertTrue(cleared.path("defaultReceiveStart").isNull());assertTrue(cleared.path("defaultReceiveEnd").isNull());
        assertTrue(cleared.path("defaultServiceDurationSeconds").isNull());assertTrue(cleared.path("remark").isNull());
    }
    @Test void statusChangesAreVersionedAndSameTargetIsNoOp() throws Exception {
        long id=store("Store","Address").path("id").asLong();String path="/stores/"+id+"/status";
        JsonNode disabled=data(send(HttpMethod.PATCH,path,Map.of("enabled",false,"version",1),200));
        assertFalse(disabled.path("enabled").asBoolean());assertEquals(2,disabled.path("version").asInt());
        error(HttpMethod.PATCH,path,Map.of("enabled",true,"version",1),409,"DATA_VERSION_CONFLICT");
        assertEquals(disabled,data(send(HttpMethod.PATCH,path,Map.of("enabled",false,"version",2),200)));
        assertTrue(data(send(HttpMethod.PATCH,path,Map.of("enabled",true,"version",2),200)).path("enabled").asBoolean());
    }
    private void task(long warehouseId,long storeId,long actor,String status) {
        jdbc.update("""
                INSERT INTO delivery_tasks (warehouse_id,store_id,business_date,store_name_snapshot,delivery_address,
                    longitude,latitude,weight_kg,volume_m3,receive_window_start,receive_window_end,
                    service_duration_seconds,status,created_by,updated_by)
                VALUES (?,?,'2026-11-07','Store','Address',119,26,1,1,'2026-11-07 01:00:00','2026-11-07 02:00:00',60,?,?,?)
                """,warehouseId,storeId,status,actor,actor);
    }
    @ParameterizedTest
    @CsvSource({"pending_ready","ready"})
    void unassignedTasksFromAnyWarehouseBlockDisable(String taskStatus) throws Exception {
        long id=store("Store","Address").path("id").asLong();long wid=warehouseId();
        long actor=user("actor","13800000001","system_admin",null).path("id").asLong();
        task(wid,id,actor,taskStatus);
        error(HttpMethod.PATCH,"/stores/"+id+"/status",Map.of("enabled",false,"version",1),409,"STORE_HAS_UNASSIGNED_TASKS");
        JsonNode after=data(send(HttpMethod.GET,"/stores/"+id,null,200));
        assertTrue(after.path("enabled").asBoolean());assertEquals(1,after.path("version").asInt());
    }
    @Test void cancelledTasksDoNotBlockDisable() throws Exception {
        long id=store("Store","Address").path("id").asLong();long wid=warehouseId();
        long actor=user("actor","13800000001","system_admin",null).path("id").asLong();task(wid,id,actor,"ready");
        jdbc.update("UPDATE delivery_tasks SET status='cancelled',cancelled_from_status='ready',cancel_reason='test cancellation',cancelled_by=?,cancelled_at=UTC_TIMESTAMP(6)",actor);
        assertFalse(data(send(HttpMethod.PATCH,"/stores/"+id+"/status",Map.of("enabled",false,"version",1),200)).path("enabled").asBoolean());
    }
    @Test void statusValidatesRequiredFields() throws Exception {
        long id=store("Store","Address").path("id").asLong();String path="/stores/"+id+"/status";
        assertTrue(data(send(HttpMethod.PATCH,path,Map.of("version",1),400)).path("errors").has("enabled"));
        assertTrue(data(send(HttpMethod.PATCH,path,Map.of("enabled",false),400)).path("errors").has("version"));
    }
    @Test void deleteIsNotExposed() throws Exception { send(HttpMethod.DELETE,"/stores/1",null,405); }

    @Test void failedReadbackRollsBackNewStore() throws Exception {
        doThrow(new IllegalStateException("simulated readback failure")).when(storeMapper).getStoreById(anyLong());
        assertThrows(jakarta.servlet.ServletException.class,
                () -> send(HttpMethod.POST, "/stores", body("Rollback test", "Rollback address"), 201));
        assertEquals(0L, jdbc.queryForObject(
                "SELECT COUNT(*) FROM stores WHERE address = 'Rollback address'", Long.class),
                "A failed create operation must not leave a committed store");
    }

}
