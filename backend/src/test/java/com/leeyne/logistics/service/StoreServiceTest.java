package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.request.store.StoreCreateRequest;
import com.leeyne.logistics.dto.request.store.StoreStatusUpdateRequest;
import com.leeyne.logistics.dto.request.store.StoreUpdateRequest;
import com.leeyne.logistics.entity.Store;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.StoreMapper;
import com.leeyne.logistics.mapper.TaskMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StoreServiceTest {
    @Mock StoreMapper mapper;
    @Mock TaskMapper taskMapper;
    @InjectMocks StoreService service;
    private static final BigDecimal LON=new BigDecimal("119.2964940"), LAT=new BigDecimal("26.0745080");
    private Store store(boolean enabled) {
        Store s=new Store();s.setId(1L);s.setName("Main");s.setAddress("Address");
        s.setLongitude(LON);s.setLatitude(LAT);s.setEnabled(enabled);s.setVersion(3);return s;
    }
    private StoreCreateRequest create(LocalTime start, LocalTime end, Integer seconds) {
        return new StoreCreateRequest(" Main "," Address ",LON,LAT,start,end,seconds,"Remark");
    }
    @Test void invalidIdAndMissingStoreUseBusinessErrors() {
        assertEquals(ErrorCode.STORE_ID_INVALID,assertThrows(BusinessException.class,()->service.getStoreById(0L)).getCode());
        assertEquals(ErrorCode.STORE_NOT_FOUND,assertThrows(BusinessException.class,()->service.getStoreById(1L)).getCode());
    }
    @ParameterizedTest
    @CsvSource({"09:00:00,NULL","NULL,10:00:00","09:00:00,09:00:00","10:00:00,09:00:00"})
    void invalidWindowIsRejectedBeforeDatabaseAccess(String start,String end) {
        var request=create(start.equals("NULL")?null:LocalTime.parse(start),end.equals("NULL")?null:LocalTime.parse(end),900);
        assertEquals(ErrorCode.STORE_RECEIVE_WINDOW_INVALID,assertThrows(BusinessException.class,()->service.createStore(request)).getCode());
        verifyNoInteractions(mapper);
    }
    @Test void serviceMustFitWithinWindow() {
        assertEquals(ErrorCode.STORE_SERVICE_DURATION_EXCEEDS_WINDOW,assertThrows(BusinessException.class,
                ()->service.createStore(create(LocalTime.of(9,0),LocalTime.of(10,0),3601))).getCode());
        verifyNoInteractions(mapper);
    }
    @Test void createNormalizesInputAcceptsExactFitAndReadsGeneratedId() {
        when(mapper.insert(any())).thenAnswer(i->{i.<Store>getArgument(0).setId(7L);return 1;});
        when(mapper.getStoreById(7L)).thenReturn(store(true));
        service.createStore(create(LocalTime.of(9,0),LocalTime.of(10,0),3600));
        var captured=ArgumentCaptor.forClass(Store.class);verify(mapper).insert(captured.capture());
        assertEquals("Main",captured.getValue().getName());assertEquals("Address",captured.getValue().getAddress());
        assertEquals(3600,captured.getValue().getDefaultServiceDurationSeconds());
    }
    @Test void duplicateLocationStopsCreate() {
        when(mapper.countByLocation("Address",LON,LAT,null)).thenReturn(1L);
        assertEquals(ErrorCode.STORE_LOCATION_DUPLICATE,assertThrows(BusinessException.class,()->service.createStore(create(null,null,null))).getCode());
        verify(mapper,never()).insert(any());
    }
    @Test void concurrentDuplicateRetainsCause() {
        var cause=new DuplicateKeyException("test collision");when(mapper.insert(any())).thenThrow(cause);
        var error=assertThrows(BusinessException.class,()->service.createStore(create(null,null,null)));
        assertEquals(ErrorCode.STORE_LOCATION_DUPLICATE,error.getCode());assertSame(cause,error.getCause());
    }
    @Test void paginationUsesSameNormalizedFilterAndProducesDisplayCode() {
        when(mapper.countByCondition("Main",true)).thenReturn(21L);
        when(mapper.selectPage("Main",true,10L,10)).thenReturn(List.of(store(true)));
        var page=service.getStorePage(" Main ",true,2,10);
        assertEquals(21,page.total());assertEquals(3,page.totalPages());
        assertEquals("FAFUST103890854050001",page.records().get(0).displayCode());
        verify(mapper).selectPage("Main",true,10L,10);
    }
    @Test void updateKeepsIdAndVersionAndExcludesSelf() {
        when(mapper.getStoreById(1L)).thenReturn(store(true));when(mapper.updateStoreInfo(any())).thenReturn(1);
        service.updateStore(1L,new StoreUpdateRequest("New","Address",LON,LAT,null,null,null,"New remark",3));
        verify(mapper).countByLocation("Address",LON,LAT,1L);
        var captured=ArgumentCaptor.forClass(Store.class);verify(mapper).updateStoreInfo(captured.capture());
        assertEquals(1L,captured.getValue().getId());assertEquals(3,captured.getValue().getVersion());
        assertEquals("New remark",captured.getValue().getRemark());
    }
    @Test void staleUpdateDoesNotWrite() {
        when(mapper.getStoreById(1L)).thenReturn(store(true));
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT,assertThrows(BusinessException.class,
                ()->service.updateStore(1L,new StoreUpdateRequest("New","Address",LON,LAT,null,null,null,null,2))).getCode());
        verify(mapper,never()).updateStoreInfo(any());
    }
    @Test void pendingTasksBlockDisableUnderStoreLock() {
        when(mapper.getStoreByIdForUpdate(1L)).thenReturn(store(true));when(taskMapper.countUnassignedByStoreId(1L)).thenReturn(1L);
        assertEquals(ErrorCode.STORE_HAS_UNASSIGNED_TASKS,assertThrows(BusinessException.class,
                ()->service.updateStoreStatus(1L,new StoreStatusUpdateRequest(false,3))).getCode());
        var order=inOrder(mapper,taskMapper);order.verify(mapper).getStoreByIdForUpdate(1L);order.verify(taskMapper).countUnassignedByStoreId(1L);
        verify(mapper,never()).updateEnabled(anyLong(),anyBoolean(),anyInt());
    }
    @Test void noPendingTasksAllowsDisable() {
        when(mapper.getStoreByIdForUpdate(1L)).thenReturn(store(true));when(mapper.updateEnabled(1L,false,3)).thenReturn(1);
        when(mapper.getStoreById(1L)).thenReturn(store(false));
        assertFalse(service.updateStoreStatus(1L,new StoreStatusUpdateRequest(false,3)).getEnabled());
        verify(taskMapper).countUnassignedByStoreId(1L);
    }
    @Test void enablingDoesNotCheckBlockingTasks() {
        when(mapper.getStoreByIdForUpdate(1L)).thenReturn(store(false));when(mapper.updateEnabled(1L,true,3)).thenReturn(1);
        when(mapper.getStoreById(1L)).thenReturn(store(true));
        service.updateStoreStatus(1L,new StoreStatusUpdateRequest(true,3));verifyNoInteractions(taskMapper);
    }
    @Test void sameStatusDoesNotWriteOrCheckTasks() {
        Store original=store(true);when(mapper.getStoreByIdForUpdate(1L)).thenReturn(original);
        assertSame(original,service.updateStoreStatus(1L,new StoreStatusUpdateRequest(true,3)));
        verifyNoInteractions(taskMapper);verify(mapper,never()).updateEnabled(anyLong(),anyBoolean(),anyInt());
    }
    @Test void statusZeroAffectedRowsIsConflict() {
        when(mapper.getStoreByIdForUpdate(1L)).thenReturn(store(true));
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT,assertThrows(BusinessException.class,
                ()->service.updateStoreStatus(1L,new StoreStatusUpdateRequest(false,3))).getCode());
    }
}
