package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.query.VehicleQueryResult;
import com.leeyne.logistics.dto.request.vehicle.VehicleCreateRequest;
import com.leeyne.logistics.dto.request.vehicle.VehicleStatusUpdateRequest;
import com.leeyne.logistics.dto.request.vehicle.VehicleUpdateRequest;
import com.leeyne.logistics.entity.Vehicle;
import com.leeyne.logistics.entity.User;
import com.leeyne.logistics.entity.Warehouse;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.VehicleMapper;
import com.leeyne.logistics.mapper.WarehouseMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.security.LoginUser;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Pure unit tests; no Spring, database, or Docker. */
@ExtendWith(MockitoExtension.class)
class VehicleServiceTest {
    @Mock VehicleMapper mapper;
    @Mock WarehouseMapper warehouseMapper;
    @Mock CurrentAccount currentAccount;

    @BeforeEach
    void defaultOperatorIsSystemAdministrator() {
        User operator = new User();
        operator.setId(999L); operator.setUsername("fixture_operator");
        operator.setPasswordHash("test-only-hash"); operator.setRole("system_admin");
        operator.setEnabled(true); operator.setAuthVersion(1);
        // Some validation tests deliberately stop before reading the operator.
        lenient().when(currentAccount.getLoginUser()).thenReturn(new LoginUser(operator));
    }

    @InjectMocks VehicleService service;
    private static final BigDecimal WEIGHT = new BigDecimal("1500.000");
    private static final BigDecimal VOLUME = new BigDecimal("8.500000");

    private Vehicle vehicle(boolean enabled) {
        Vehicle v = new Vehicle(); v.setId(1L); v.setPlateNumber("AB12345");
        v.setWarehouseId(10L); v.setCapacityWeightKg(WEIGHT); v.setCapacityVolumeM3(VOLUME);
        v.setEnabled(enabled); v.setVersion(3); return v;
    }
    private VehicleQueryResult detail() {
        VehicleQueryResult v = new VehicleQueryResult(); v.setId(1L); v.setPlateNumber("AB12345");
        v.setWarehouseId(10L); v.setWarehouseName("Central"); v.setEnabled(true); v.setVersion(3); return v;
    }
    private VehicleCreateRequest create() { return new VehicleCreateRequest(" ab12345 ", 10L, WEIGHT, VOLUME, "test"); }
    private VehicleUpdateRequest update(int version) { return new VehicleUpdateRequest(" ab12345 ", WEIGHT, VOLUME, "test", version); }

    @Test void invalidDetailIdDoesNotQueryDatabase() {
        assertEquals(ErrorCode.VEHICLE_ID_INVALID, assertThrows(BusinessException.class, () -> service.getVehicleDetailById(0L)).getCode());
        assertEquals(ErrorCode.VEHICLE_ID_INVALID, assertThrows(BusinessException.class, () -> service.getVehicleDetailById(null)).getCode());
        verifyNoInteractions(mapper);
    }
    @Test void missingDetailReturnsNotFound() {
        assertEquals(ErrorCode.VEHICLE_NOT_FOUND, assertThrows(BusinessException.class, () -> service.getVehicleDetailById(1L)).getCode());
    }
    @Test void createRequiresExistingWarehouse() {
        assertEquals(ErrorCode.WAREHOUSE_NOT_FOUND, assertThrows(BusinessException.class, () -> service.createVehicle(create())).getCode());
        verifyNoInteractions(mapper);
    }
    @Test void createNormalizesPlateAndReadsJoinedResultAfterInsert() {
        when(warehouseMapper.getWarehouseById(10L)).thenReturn(new Warehouse());
        when(mapper.insert(any())).thenAnswer(i -> { i.<Vehicle>getArgument(0).setId(7L); return 1; });
        VehicleQueryResult saved = detail(); when(mapper.getVehicleDetailById(7L)).thenReturn(saved);
        assertSame(saved, service.createVehicle(create()));
        var captured = ArgumentCaptor.forClass(Vehicle.class); verify(mapper).insert(captured.capture());
        assertEquals("AB12345", captured.getValue().getPlateNumber());
        assertEquals(10L, captured.getValue().getWarehouseId());
        verify(mapper).countByPlateNumber("AB12345", null);
    }
    @Test void duplicatePlateStopsCreate() {
        when(warehouseMapper.getWarehouseById(10L)).thenReturn(new Warehouse());
        when(mapper.countByPlateNumber("AB12345", null)).thenReturn(1L);
        assertEquals(ErrorCode.VEHICLE_PLATE_DUPLICATE, assertThrows(BusinessException.class, () -> service.createVehicle(create())).getCode());
        verify(mapper, never()).insert(any());
    }
    @Test void concurrentUniqueCollisionIsTranslated() {
        when(warehouseMapper.getWarehouseById(10L)).thenReturn(new Warehouse());
        DuplicateKeyException cause = new DuplicateKeyException("test collision"); when(mapper.insert(any())).thenThrow(cause);
        BusinessException error = assertThrows(BusinessException.class, () -> service.createVehicle(create()));
        assertEquals(ErrorCode.VEHICLE_PLATE_DUPLICATE, error.getCode()); assertSame(cause, error.getCause());
    }
    @Test void paginationNormalizesPlateAndKeepsFiltersConsistent() {
        when(mapper.countByCondition("AB", 10L, false)).thenReturn(21L);
        when(mapper.selectPage("AB", 10L, false, 10L, 10)).thenReturn(List.of(detail()));
        var page = service.getVehiclePage(" ab ", 10L, false, 2, 10);
        assertEquals(21, page.total()); assertEquals(3, page.totalPages());
        assertEquals("Central", page.records().get(0).warehouseName());
        verify(mapper).selectPage("AB", 10L, false, 10L, 10);
    }
    @Test void paginationRejectsInvalidArgumentsBeforeQueries() {
        assertEquals(ErrorCode.PAGE_NUMBER_INVALID, assertThrows(BusinessException.class, () -> service.getVehiclePage(null,null,null,0,10)).getCode());
        assertEquals(ErrorCode.PAGE_SIZE_INVALID, assertThrows(BusinessException.class, () -> service.getVehiclePage(null,null,null,1,101)).getCode());
        assertEquals(ErrorCode.WAREHOUSE_ID_INVALID, assertThrows(BusinessException.class, () -> service.getVehiclePage(null,0L,null,1,10)).getCode());
        verifyNoInteractions(mapper);
    }
    @Test void updateUsesIdAndVersionAndExcludesCurrentPlate() {
        when(mapper.getVehicleById(1L)).thenReturn(vehicle(true)); when(mapper.updateVehicleInfo(any())).thenReturn(1);
        when(mapper.getVehicleDetailById(1L)).thenReturn(detail()); service.updateVehicle(1L,update(3));
        var captured=ArgumentCaptor.forClass(Vehicle.class); verify(mapper).updateVehicleInfo(captured.capture());
        assertEquals(1L,captured.getValue().getId()); assertEquals(3,captured.getValue().getVersion());
        assertEquals("AB12345",captured.getValue().getPlateNumber()); verify(mapper).countByPlateNumber("AB12345",1L);
    }
    @Test void staleUpdateDoesNotWrite() {
        when(mapper.getVehicleById(1L)).thenReturn(vehicle(true));
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT,assertThrows(BusinessException.class,()->service.updateVehicle(1L,update(2))).getCode());
        verify(mapper,never()).updateVehicleInfo(any());
    }
    @Test void duplicateUpdateDoesNotWrite() {
        when(mapper.getVehicleById(1L)).thenReturn(vehicle(true)); when(mapper.countByPlateNumber("AB12345",1L)).thenReturn(1L);
        assertEquals(ErrorCode.VEHICLE_PLATE_DUPLICATE,assertThrows(BusinessException.class,()->service.updateVehicle(1L,update(3))).getCode());
        verify(mapper,never()).updateVehicleInfo(any());
    }
    @Test void zeroAffectedRowsBecomesConflict() {
        when(mapper.getVehicleById(1L)).thenReturn(vehicle(true));
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT,assertThrows(BusinessException.class,()->service.updateVehicle(1L,update(3))).getCode());
    }
    @Test void sameStatusIsNoOp() {
        when(mapper.getVehicleById(1L)).thenReturn(vehicle(true)); when(mapper.getVehicleDetailById(1L)).thenReturn(detail());
        service.updateVehicleStatus(1L,new VehicleStatusUpdateRequest(true,3));
        verify(mapper,never()).updateEnabled(anyLong(),anyBoolean(),anyInt());
    }
    @Test void statusWritesExplicitTargetAndClientVersion() {
        when(mapper.getVehicleById(1L)).thenReturn(vehicle(true)); when(mapper.updateEnabled(1L,false,3)).thenReturn(1);
        when(mapper.getVehicleDetailById(1L)).thenReturn(detail()); service.updateVehicleStatus(1L,new VehicleStatusUpdateRequest(false,3));
        verify(mapper).updateEnabled(1L,false,3);
    }
    @Test void staleStatusAndMissingTargetAreRejected() {
        when(mapper.getVehicleById(1L)).thenReturn(vehicle(true));
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT,assertThrows(BusinessException.class,()->service.updateVehicleStatus(1L,new VehicleStatusUpdateRequest(false,2))).getCode());
        assertEquals(ErrorCode.VEHICLE_NOT_FOUND,assertThrows(BusinessException.class,()->service.updateVehicleStatus(99L,new VehicleStatusUpdateRequest(false,1))).getCode());
        verify(mapper,never()).updateEnabled(anyLong(),anyBoolean(),anyInt());
    }
}
