package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.request.store.StoreCreateRequest;
import com.leeyne.logistics.dto.request.store.StoreStatusUpdateRequest;
import com.leeyne.logistics.dto.request.store.StoreUpdateRequest;
import com.leeyne.logistics.dto.response.StoreResponse;
import com.leeyne.logistics.entity.Store;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.StoreMapper;
import com.leeyne.logistics.mapper.TaskMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;

@Service
public class StoreService {
    private final StoreMapper storeMapper;
    private final TaskMapper taskMapper;

    public StoreService(StoreMapper storeMapper, TaskMapper taskMapper) {
        this.storeMapper = storeMapper;
        this.taskMapper = taskMapper;
    }

    public Store getStoreById(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(ErrorCode.STORE_ID_INVALID);
        }

        Store store = storeMapper.getStoreById(id);

        if (store == null) {
            throw new BusinessException(ErrorCode.STORE_NOT_FOUND);
        }
        return store;
    }

    private void validateDefaultReceiveWindow(LocalTime start, LocalTime end, Integer serviceSeconds) {
        if ((start == null) != (end == null)) {
            throw new BusinessException(ErrorCode.STORE_RECEIVE_WINDOW_INVALID);
        }

        if (start == null) return;

        if (!end.isAfter(start)) {
            throw new BusinessException(ErrorCode.STORE_RECEIVE_WINDOW_INVALID);
        }

        // 检查服务时长是否合理
        long windowSeconds = Duration.between(start, end).getSeconds();
        if (serviceSeconds != null && windowSeconds < serviceSeconds) {
            throw new BusinessException(ErrorCode.STORE_SERVICE_DURATION_EXCEEDS_WINDOW);
        }
    }

    @Transactional
    public Store createStore(StoreCreateRequest request) {
        validateDefaultReceiveWindow(request.defaultReceiveStart(), request.defaultReceiveEnd(), request.defaultServiceDurationSeconds());

        String name = request.name().strip();
        String address = request.address().strip();

        if (storeMapper.countByLocation(address, request.longitude(), request.latitude(), null) > 0) {
            throw new BusinessException(ErrorCode.STORE_LOCATION_DUPLICATE);
        }

        Store store = new Store();
        store.setName(name);
        store.setAddress(address);
        store.setLongitude(request.longitude());
        store.setLatitude(request.latitude());
        store.setDefaultReceiveStart(request.defaultReceiveStart());
        store.setDefaultReceiveEnd(request.defaultReceiveEnd());
        store.setDefaultServiceDurationSeconds(request.defaultServiceDurationSeconds());
        store.setRemark(request.remark());

        try {
            int insertedRows = storeMapper.insert(store);

            if (insertedRows != 1) {
                throw new IllegalStateException("新增门店影响行数异常");
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.STORE_LOCATION_DUPLICATE, e);
        }

        return getStoreById(store.getId());
    }

    @Transactional(readOnly = true)
    public PageResponse<StoreResponse> getStorePage(String name, Boolean enabled, Integer page, Integer size) {

        if (page < 1) {
            throw new BusinessException(ErrorCode.PAGE_NUMBER_INVALID);
        }

        if (size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.PAGE_SIZE_INVALID);
        }

        String keyword = name == null ? null : name.strip();
        long offset = (page - 1L) * size;

        long totalStores = storeMapper.countByCondition(keyword, enabled);

        List<Store> stores = storeMapper.selectPage(keyword, enabled, offset, size);

        List<StoreResponse> storeRecords = stores.stream().map(StoreResponse::from).toList();
        long totalPages = totalStores / size + (totalStores % size == 0 ? 0 : 1);

        return new PageResponse<>(storeRecords, totalStores, page, size, totalPages);
    }

    @Transactional
    public Store updateStore(Long id, StoreUpdateRequest request) {
        Store existingStore = getStoreById(id);

        if (!existingStore.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        validateDefaultReceiveWindow(request.defaultReceiveStart(), request.defaultReceiveEnd(), request.defaultServiceDurationSeconds());

        String name = request.name().strip();
        String address = request.address().strip();

        if (storeMapper.countByLocation(address, request.longitude(), request.latitude(), id) > 0) {
            throw new BusinessException(ErrorCode.STORE_LOCATION_DUPLICATE);
        }

        Store store = new Store();
        store.setId(id);
        store.setName(name);
        store.setAddress(address);
        store.setLongitude(request.longitude());
        store.setLatitude(request.latitude());
        store.setDefaultReceiveStart(request.defaultReceiveStart());
        store.setDefaultReceiveEnd(request.defaultReceiveEnd());
        store.setDefaultServiceDurationSeconds(request.defaultServiceDurationSeconds());
        store.setRemark(request.remark());
        store.setVersion(request.version());

        try {
            int updatedRows = storeMapper.updateStoreInfo(store);

            if (updatedRows != 1) {
                throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.STORE_LOCATION_DUPLICATE, e);
        }
        return getStoreById(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Store updateStoreStatus(Long id, StoreStatusUpdateRequest request) {

        if (id == null || id <= 0) {
            throw new BusinessException(ErrorCode.STORE_ID_INVALID);
        }

        Store store = storeMapper.getStoreByIdForUpdate(id);

        if (store == null) {
            throw new BusinessException(ErrorCode.STORE_NOT_FOUND);
        }

        if (!store.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        if (Objects.equals(store.getEnabled(), request.enabled())) {
            return store;
        }

        if (!request.enabled() && taskMapper.countUnassignedByStoreId(id) > 0) {
            throw new BusinessException(ErrorCode.STORE_HAS_UNASSIGNED_TASKS);
        }

        int updatedRows = storeMapper.updateEnabled(id, request.enabled(), request.version());

        if (updatedRows != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        return getStoreById(id);
    }


}
