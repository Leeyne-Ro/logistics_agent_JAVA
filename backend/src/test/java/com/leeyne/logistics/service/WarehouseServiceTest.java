package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.request.warehouse.WarehouseCreateRequest;
import com.leeyne.logistics.dto.request.warehouse.WarehouseUpdateRequest;
import com.leeyne.logistics.dto.request.warehouse.WarehouseStatusUpdateRequest;
import com.leeyne.logistics.mapper.UserMapper;
import com.leeyne.logistics.entity.Warehouse;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.WarehouseMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Pure warehouse business unit tests; Mapper is mocked. */
@ExtendWith(MockitoExtension.class)
class WarehouseServiceTest {
    @Mock WarehouseMapper mapper;
    @Mock UserMapper userMapper;
    @InjectMocks WarehouseService service;
    private static final BigDecimal LON = new BigDecimal("119.2964940");
    private static final BigDecimal LAT = new BigDecimal("26.0745080");

    private Warehouse warehouse() {
        Warehouse warehouse = new Warehouse(); warehouse.setId(1L); warehouse.setName("Main");
        warehouse.setAddress("Address"); warehouse.setLongitude(LON); warehouse.setLatitude(LAT);
        warehouse.setVersion(3); warehouse.setEnabled(false);
        return warehouse;
    }

    @Test
    void invalidIdIsRejectedBeforeQuery() {
        assertEquals(ErrorCode.WAREHOUSE_ID_INVALID,
                assertThrows(BusinessException.class, () -> service.getWarehouseById(0L)).getCode());
        verifyNoInteractions(mapper);
    }

    @Test
    void missingWarehouseBecomesBusinessError() {
        assertEquals(ErrorCode.WAREHOUSE_NOT_FOUND,
                assertThrows(BusinessException.class, () -> service.getWarehouseById(1L)).getCode());
    }

    @Test
    void duplicateLocationStopsCreate() {
        when(mapper.countByLocation("Address", LON, LAT, null)).thenReturn(1L);
        assertEquals(ErrorCode.WAREHOUSE_LOCATION_DUPLICATE, assertThrows(BusinessException.class,
                () -> service.createWarehouse(new WarehouseCreateRequest("Main", "Address", LON, LAT, null))).getCode());
        verify(mapper, never()).insert(any());
    }

    @Test
    void createNormalizesInputAndUsesGeneratedIdForReadback() {
        when(mapper.insert(any())).thenAnswer(invocation -> {
            invocation.<Warehouse>getArgument(0).setId(7L); return 1;
        });
        when(mapper.getWarehouseById(7L)).thenReturn(warehouse());
        service.createWarehouse(new WarehouseCreateRequest(" Main ", " Address ", LON, LAT, "Test"));
        ArgumentCaptor<Warehouse> saved = ArgumentCaptor.forClass(Warehouse.class);
        verify(mapper).insert(saved.capture());
        assertEquals("Main", saved.getValue().getName()); assertEquals("Address", saved.getValue().getAddress());
        verify(mapper).getWarehouseById(7L);
    }

    @Test
    void concurrentUniqueCollisionRetainsCause() {
        DuplicateKeyException cause = new DuplicateKeyException("test collision");
        when(mapper.insert(any())).thenThrow(cause);
        BusinessException error = assertThrows(BusinessException.class,
                () -> service.createWarehouse(new WarehouseCreateRequest("Main", "Address", LON, LAT, null)));
        assertEquals(ErrorCode.WAREHOUSE_LOCATION_DUPLICATE, error.getCode()); assertSame(cause, error.getCause());
    }

    @Test
    void listAndCountMustReceiveIdenticalNormalizedFilter() {
        when(mapper.countByCondition("Main", false)).thenReturn(1L);
        when(mapper.selectPage(any(), eq(false), eq(0L), eq(10))).thenReturn(List.of(warehouse()));
        var page = service.getWarehousePage(" Main ", false, 1, 10);
        assertEquals(1, page.total());
        verify(mapper).selectPage("Main", false, 0L, 10);
    }

    @Test
    void largePageNumberDoesNotOverflowIntegerOffset() {
        long offset = (Integer.MAX_VALUE - 1L) * 100;
        when(mapper.selectPage(null, null, offset, 100)).thenReturn(List.of());
        service.getWarehousePage(null, null, Integer.MAX_VALUE, 100);
        verify(mapper).selectPage(null, null, offset, 100);
    }

    @Test
    void staleVersionStopsUpdateBeforeWrite() {
        when(mapper.getWarehouseById(1L)).thenReturn(warehouse());
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT, assertThrows(BusinessException.class,
                () -> service.updateWarehouseInfo(1L, new WarehouseUpdateRequest("Main", "Address", LON, LAT, null, 2))).getCode());
        verify(mapper, never()).updateWarehouseInfo(any());
    }

    @Test
    void basicUpdateUsesIdAndVersionAndExcludesSelfFromLocationCheck() {
        when(mapper.getWarehouseById(1L)).thenReturn(warehouse());
        when(mapper.updateWarehouseInfo(any())).thenReturn(1);
        service.updateWarehouseInfo(1L, new WarehouseUpdateRequest(" Main ", " Address ", LON, LAT, "New", 3));
        verify(mapper).countByLocation("Address", LON, LAT, 1L);
        ArgumentCaptor<Warehouse> changed = ArgumentCaptor.forClass(Warehouse.class);
        verify(mapper).updateWarehouseInfo(changed.capture());
        assertEquals(1L, changed.getValue().getId()); assertEquals(3, changed.getValue().getVersion());
    }

    @Test
    void zeroAffectedRowsBecomesVersionConflict() {
        when(mapper.getWarehouseById(1L)).thenReturn(warehouse());
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT, assertThrows(BusinessException.class,
                () -> service.updateWarehouseInfo(1L, new WarehouseUpdateRequest("Main", "Address", LON, LAT, null, 3))).getCode());
    }

    @Test
    void statusRejectsInvalidOrMissingWarehouse() {
        assertEquals(ErrorCode.WAREHOUSE_ID_INVALID, assertThrows(BusinessException.class,
                () -> service.updateWarehouseStatus(null, new WarehouseStatusUpdateRequest(true, 1))).getCode());
        assertEquals(ErrorCode.WAREHOUSE_ID_INVALID, assertThrows(BusinessException.class,
                () -> service.updateWarehouseStatus(0L, new WarehouseStatusUpdateRequest(true, 1))).getCode());
        assertEquals(ErrorCode.WAREHOUSE_NOT_FOUND, assertThrows(BusinessException.class,
                () -> service.updateWarehouseStatus(1L, new WarehouseStatusUpdateRequest(true, 1))).getCode());
        verifyNoInteractions(userMapper);
    }

    @Test
    void statusRejectsStaleVersionBeforeCheckingAdministrators() {
        when(mapper.getWarehouseByIdForUpdate(1L)).thenReturn(warehouse());
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT, assertThrows(BusinessException.class,
                () -> service.updateWarehouseStatus(1L, new WarehouseStatusUpdateRequest(true, 2))).getCode());
        verifyNoInteractions(userMapper);
        verify(mapper, never()).updateEnabled(anyLong(), anyBoolean(), anyInt());
    }

    @Test
    void repeatedStatusDoesNotWriteOrIncrementVersion() {
        Warehouse current = warehouse();
        when(mapper.getWarehouseByIdForUpdate(1L)).thenReturn(current);
        assertSame(current, service.updateWarehouseStatus(1L, new WarehouseStatusUpdateRequest(false, 3)));
        verifyNoInteractions(userMapper);
        verify(mapper, never()).updateEnabled(anyLong(), anyBoolean(), anyInt());
    }

    @Test
    void warehouseWithoutEnabledAdminCannotBeEnabled() {
        when(mapper.getWarehouseByIdForUpdate(1L)).thenReturn(warehouse());
        assertEquals(ErrorCode.WAREHOUSE_ADMIN_REQUIRED, assertThrows(BusinessException.class,
                () -> service.updateWarehouseStatus(1L, new WarehouseStatusUpdateRequest(true, 3))).getCode());
        verify(mapper, never()).updateEnabled(anyLong(), anyBoolean(), anyInt());
    }

    @Test
    void enableChecksAdministratorUnderWarehouseLockThenWritesClientVersion() {
        when(mapper.getWarehouseByIdForUpdate(1L)).thenReturn(warehouse());
        when(userMapper.countActivateWarehouseAdmins(1L)).thenReturn(1L);
        when(mapper.updateEnabled(1L, true, 3)).thenReturn(1);
        Warehouse saved = warehouse(); saved.setEnabled(true); saved.setVersion(4);
        when(mapper.getWarehouseById(1L)).thenReturn(saved);
        assertSame(saved, service.updateWarehouseStatus(1L, new WarehouseStatusUpdateRequest(true, 3)));
        var order = inOrder(mapper, userMapper);
        order.verify(mapper).getWarehouseByIdForUpdate(1L);
        order.verify(userMapper).countActivateWarehouseAdmins(1L);
        order.verify(mapper).updateEnabled(1L, true, 3);
    }

    @Test
    void disablingDoesNotRequireEnabledAdministrator() {
        Warehouse current = warehouse(); current.setEnabled(true);
        when(mapper.getWarehouseByIdForUpdate(1L)).thenReturn(current);
        when(mapper.updateEnabled(1L, false, 3)).thenReturn(1);
        when(mapper.getWarehouseById(1L)).thenReturn(warehouse());
        assertFalse(service.updateWarehouseStatus(1L, new WarehouseStatusUpdateRequest(false, 3)).getEnabled());
        verifyNoInteractions(userMapper);
    }

    @Test
    void statusZeroAffectedRowsBecomesVersionConflict() {
        when(mapper.getWarehouseByIdForUpdate(1L)).thenReturn(warehouse());
        when(userMapper.countActivateWarehouseAdmins(1L)).thenReturn(1L);
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT, assertThrows(BusinessException.class,
                () -> service.updateWarehouseStatus(1L, new WarehouseStatusUpdateRequest(true, 3))).getCode());
    }

}
