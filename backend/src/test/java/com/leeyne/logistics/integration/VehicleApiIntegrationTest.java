package com.leeyne.logistics.integration;

import com.leeyne.logistics.dto.request.vehicle.VehicleCreateRequest;
import com.leeyne.logistics.service.VehicleService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Vehicle HTTP contracts and SQL integration, isolated from the development database. */
class VehicleApiIntegrationTest extends MySqlIntegrationSupport {
    @Autowired VehicleService vehicleService;

    private Map<String,Object> body(long warehouseId,String plate) {
        var b=new HashMap<String,Object>(); b.put("plateNumber",plate); b.put("warehouseId",warehouseId);
        b.put("capacityWeightKg",new BigDecimal("1500.000")); b.put("capacityVolumeM3",new BigDecimal("8.500000"));
        b.put("remark","test fixture"); return b;
    }
    private long seed(long warehouseId,String plate,boolean enabled) {
        // Direct fixtures keep detail, update and status tests independent of a broken create endpoint.
        jdbc.update("INSERT INTO vehicles (plate_number,warehouse_id,capacity_weight_kg,capacity_volume_m3,enabled,version) VALUES (?,?,1500,8.5,?,1)",plate,warehouseId,enabled);
        return jdbc.queryForObject("SELECT id FROM vehicles WHERE plate_number=?",Long.class,plate);
    }
    private JsonNode detail(long id) throws Exception { return data(send(HttpMethod.GET,"/vehicles/"+id,null,200)); }

    @Test void createUsesPostAndReturns201() throws Exception {
        long wid=warehouseId();
        JsonNode created=data(send(HttpMethod.POST,"/vehicles",body(wid,"ab12345"),201));
        assertEquals("AB12345",created.path("plateNumber").asText());
        assertTrue(created.path("enabled").asBoolean()); assertEquals(1,created.path("version").asInt());
        assertEquals("Warehouse",created.path("warehouseName").asText());
    }
    @Test void creationServiceExecutesRealInsertAndNormalizesPlate() throws Exception {
        long wid=warehouseId();
        var result=asOperator(() -> vehicleService.createVehicle(new VehicleCreateRequest(" ab12345 ",wid,new BigDecimal("1500.000"),new BigDecimal("8.500000"),"test")));
        assertEquals("AB12345",result.getPlateNumber()); assertEquals("Warehouse",result.getWarehouseName());
        assertTrue(result.getEnabled()); assertEquals(1,result.getVersion());
        assertNotNull(result.getCreatedAt()); assertNotNull(result.getUpdatedAt());
        assertEquals(wid,detail(result.getId()).path("warehouseId").asLong());
    }
    @Test void duplicatePlateIsRejectedAcrossWarehousesAndDisabledVehicles() throws Exception {
        long first=warehouseId(); long second=warehouse("Other","Other address").path("id").asLong();
        seed(first,"AB12345",false);
        var error=assertThrows(com.leeyne.logistics.exception.BusinessException.class,
                ()->asOperator(() -> vehicleService.createVehicle(new VehicleCreateRequest("ab12345",second,BigDecimal.ONE,BigDecimal.ONE,null))));
        assertEquals(com.leeyne.logistics.exception.ErrorCode.VEHICLE_PLATE_DUPLICATE,error.getCode());
        assertThrows(DuplicateKeyException.class,()->seed(second,"AB12345",true));
        assertEquals(1L,jdbc.queryForObject("SELECT COUNT(*) FROM vehicles",Long.class));
    }
    @Test void detailReturnsCapacityWarehouseNameAndDates() throws Exception {
        long wid=warehouseId(); long id=seed(wid,"AB12345",true); JsonNode result=detail(id);
        assertEquals("AB12345",result.path("plateNumber").asText());
        assertEquals("Warehouse",result.path("warehouseName").asText());
        assertEquals(0,new BigDecimal("1500").compareTo(result.path("capacityWeightKg").decimalValue()));
        assertTrue(result.hasNonNull("createdAt")); assertTrue(result.hasNonNull("updatedAt"));
    }
    @ParameterizedTest
    @CsvSource({"0,400,VEHICLE_ID_INVALID","999999,404,VEHICLE_NOT_FOUND"})
    void detailRejectsInvalidOrMissingId(long id,int status,String code) throws Exception {
        error(HttpMethod.GET,"/vehicles/"+id,null,status,code);
    }
    @Test void joinedListFiltersAndPaginationAgreeWithCount() throws Exception {
        long first=warehouseId(); long second=warehouse("Other","Other address").path("id").asLong();
        long a=seed(first,"AB12345",true); seed(first,"AC12345",false); seed(second,"AB54321",true);
        JsonNode filtered=data(send(HttpMethod.GET,"/vehicles?plateNumber=%20ab%20&warehouseId="+first+"&enabled=true",null,200));
        assertEquals(1,filtered.path("total").asInt()); assertEquals(1,filtered.path("records").size());
        assertEquals(a,filtered.path("records").get(0).path("id").asLong());
        assertEquals("Warehouse",filtered.path("records").get(0).path("warehouseName").asText());
        JsonNode page=data(send(HttpMethod.GET,"/vehicles?page=2&size=1",null,200));
        assertEquals(3,page.path("total").asInt()); assertEquals(3,page.path("totalPages").asInt());
        assertEquals(1,page.path("records").size());
        assertEquals(0,data(send(HttpMethod.GET,"/vehicles?page=4&size=1",null,200)).path("records").size());
        assertEquals(0,data(send(HttpMethod.GET,"/vehicles?warehouseId=999999",null,200)).path("total").asInt());
    }
    @ParameterizedTest
    @CsvSource({"page=0,PAGE_NUMBER_INVALID","size=101,PAGE_SIZE_INVALID","warehouseId=0,WAREHOUSE_ID_INVALID"})
    void pageRejectsInvalidArguments(String query,String code) throws Exception {
        error(HttpMethod.GET,"/vehicles?"+query,null,400,code);
    }
    @Test void updateBindsPathIdAndJsonBodyAndPreservesWarehouse() throws Exception {
        long wid=warehouseId(); long id=seed(wid,"AB12345",true); JsonNode before=detail(id);
        var update=body(wid,"AB12345"); update.remove("warehouseId"); update.put("version",1);
        update.put("capacityWeightKg",new BigDecimal("1800.000"));
        JsonNode result=data(send(HttpMethod.PUT,"/vehicles/"+id,update,200));
        assertEquals(2,result.path("version").asInt()); assertEquals(wid,result.path("warehouseId").asLong());
        assertEquals("Warehouse",result.path("warehouseName").asText()); assertTrue(result.path("enabled").asBoolean());
        assertEquals(before.path("createdAt"),result.path("createdAt"));
        assertEquals(0,new BigDecimal("1800").compareTo(result.path("capacityWeightKg").decimalValue()));
        error(HttpMethod.PUT,"/vehicles/"+id,update,409,"DATA_VERSION_CONFLICT");
    }
    @Test void statusChangesMustIncrementVersionAndPreserveDetails() throws Exception {
        long wid=warehouseId(); long id=seed(wid,"AB12345",true); JsonNode before=detail(id);
        JsonNode disabled=data(send(HttpMethod.PATCH,"/vehicles/"+id+"/status",Map.of("enabled",false,"version",1),200));
        assertFalse(disabled.path("enabled").asBoolean()); assertEquals(2,disabled.path("version").asInt());
        assertEquals(before.path("plateNumber"),disabled.path("plateNumber"));
        assertEquals(before.path("warehouseId"),disabled.path("warehouseId"));
        assertEquals(before.path("capacityWeightKg"),disabled.path("capacityWeightKg"));
        JsonNode repeated=data(send(HttpMethod.PATCH,"/vehicles/"+id+"/status",Map.of("enabled",false,"version",2),200));
        assertEquals(disabled,repeated);
        JsonNode enabled=data(send(HttpMethod.PATCH,"/vehicles/"+id+"/status",Map.of("enabled",true,"version",2),200));
        assertTrue(enabled.path("enabled").asBoolean()); assertEquals(3,enabled.path("version").asInt());
    }
    @Test void oldStatusVersionCannotBeReusedAfterSuccessfulChange() throws Exception {
        long id=seed(warehouseId(),"AB12345",true);
        send(HttpMethod.PATCH,"/vehicles/"+id+"/status",Map.of("enabled",false,"version",1),200);
        error(HttpMethod.PATCH,"/vehicles/"+id+"/status",Map.of("enabled",true,"version",1),409,"DATA_VERSION_CONFLICT");
    }
    @Test void unchangedTargetDoesNotIncrementVersion() throws Exception {
        long id=seed(warehouseId(),"AB12345",true); JsonNode before=detail(id);
        assertEquals(before,data(send(HttpMethod.PATCH,"/vehicles/"+id+"/status",Map.of("enabled",true,"version",1),200)));
    }
    @Test void statusRejectsMissingFieldsAndInvalidTargets() throws Exception {
        long id=seed(warehouseId(),"AB12345",true); String path="/vehicles/"+id+"/status";
        assertTrue(data(send(HttpMethod.PATCH,path,Map.of("version",1),400)).path("errors").has("enabled"));
        assertTrue(data(send(HttpMethod.PATCH,path,Map.of("enabled",false),400)).path("errors").has("version"));
        error(HttpMethod.PATCH,"/vehicles/0/status",Map.of("enabled",false,"version",1),400,"VEHICLE_ID_INVALID");
        error(HttpMethod.PATCH,"/vehicles/999999/status",Map.of("enabled",false,"version",1),404,"VEHICLE_NOT_FOUND");
    }
    @Test void warehouseRenameAndDisabledStateDoNotHideVehicle() throws Exception {
        long wid=warehouseId(); long id=seed(wid,"AB12345",false);
        var update=warehouseBody("Renamed","Address"); update.put("version",1);
        send(HttpMethod.PUT,"/warehouses/"+wid,update,200);
        assertEquals("Renamed",detail(id).path("warehouseName").asText());
        assertEquals("Renamed",data(send(HttpMethod.GET,"/vehicles?enabled=false",null,200)).path("records").get(0).path("warehouseName").asText());
    }
    @Test void databaseRejectsNonPositiveCapacities() throws Exception {
        long wid=warehouseId();
        var error = assertThrows(org.springframework.dao.DataAccessException.class, () -> jdbc.update(
                "INSERT INTO vehicles (plate_number,warehouse_id,capacity_weight_kg,capacity_volume_m3) VALUES ('BADCAP',?,0,1)", wid));
        var cause = assertInstanceOf(java.sql.SQLException.class, error.getMostSpecificCause());
        assertEquals(3819, cause.getErrorCode(), "MySQL must reject the capacity CHECK constraint");
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM vehicles WHERE plate_number = 'BADCAP'", Long.class));
    }
    @Test void deletionIsNotExposed() throws Exception { send(HttpMethod.DELETE,"/vehicles/1",null,405); }
}
