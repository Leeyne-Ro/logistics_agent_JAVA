package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.request.TaskCancelRequest;
import com.leeyne.logistics.dto.request.TaskCreateRequest;
import com.leeyne.logistics.dto.request.TaskReadyRequest;
import com.leeyne.logistics.dto.request.TaskUpdateRequest;
import com.leeyne.logistics.dto.response.StoreResponse;
import com.leeyne.logistics.dto.response.TaskResponse;
import com.leeyne.logistics.entity.Store;
import com.leeyne.logistics.entity.Task;
import com.leeyne.logistics.entity.Warehouse;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.OperationLogMapper;
import com.leeyne.logistics.mapper.StoreMapper;
import com.leeyne.logistics.mapper.TaskMapper;
import com.leeyne.logistics.mapper.WarehouseMapper;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.security.LoginUser;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.List;
import java.util.Objects;

@Service
public class TaskService {
    private final TaskMapper taskMapper;
    private final CurrentAccount currentAccount;
    private final WarehouseMapper warehouseMapper;
    private final StoreMapper storeMapper;
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private record ReceiveWindow(LocalDateTime startUtc, LocalDateTime endUtc) {}
    private final OperationLogMapper operationLogMapper;

    public TaskService(TaskMapper taskMapper, CurrentAccount currentAccount, WarehouseMapper warehouseMapper, StoreMapper storeMapper, OperationLogMapper operationLogMapper) {
        this.taskMapper = taskMapper;
        this.currentAccount = currentAccount;
        this.warehouseMapper = warehouseMapper;
        this.storeMapper = storeMapper;
        this.operationLogMapper = operationLogMapper;
    }

    private long resolveTaskWarehouseId(LoginUser loginUser, Long requestedWarehouseId) {

        // 系统管理员需要指定仓库
        if ("system_admin".equals(loginUser.getRole())) {
            if (requestedWarehouseId == null || requestedWarehouseId <= 0) {
                throw new BusinessException(ErrorCode.WAREHOUSE_ID_INVALID);
            }

            return requestedWarehouseId;
        }

        // 司机无权创建
        if (!"warehouse_admin".equals(loginUser.getRole()) && !"dispatcher".equals(loginUser.getRole())) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        Long ownWarehouseId = loginUser.getWarehouseId();

        if (ownWarehouseId == null || ownWarehouseId <= 0) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        if (requestedWarehouseId != null && !requestedWarehouseId.equals(ownWarehouseId)) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        return ownWarehouseId;
    }

    // 仓库检查
    private Warehouse lockEnabledWarehouse(Long warehouseId) {
        Warehouse warehouse = warehouseMapper.getWarehouseByIdForUpdate(warehouseId);

        if (warehouse == null) {
            throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
        }

        if (!Boolean.TRUE.equals(warehouse.getEnabled())) {
            throw new BusinessException(ErrorCode.WAREHOUSE_DISABLED);
        }

        return warehouse;
    }

    // 门店检查
    private Store lockEnabledStore(Long storeId) {

        if (storeId == null || storeId <= 0) {
            throw new BusinessException(ErrorCode.STORE_ID_INVALID);
        }

        Store store = storeMapper.getStoreByIdForUpdate(storeId);

        if (store == null) {
            throw new BusinessException(ErrorCode.STORE_NOT_FOUND);
        }

        if (!Boolean.TRUE.equals(store.getEnabled())) {
            throw new BusinessException(ErrorCode.STORE_DISABLED);
        }

        return store;
    }

    // 检查时间和服务时长
    private ReceiveWindow resolveReceiveWindow(LocalDate date, LocalTime start, LocalTime end, Integer serviceSeconds) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw new BusinessException(ErrorCode.TASK_RECEIVE_WINDOW_INVALID);
        }

        if (serviceSeconds == null || serviceSeconds < 0 || serviceSeconds > 86399) {
            throw new BusinessException(ErrorCode.TASK_SERVICE_DURATION_INVALID);
        }

        LocalDateTime startUtc = date.atTime(start)
                .atZone(SHANGHAI)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();

        LocalDateTime endUtc = date.atTime(end)
                .atZone(SHANGHAI)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();

        if (!endUtc.isAfter(startUtc)) {
            throw new BusinessException(ErrorCode.TASK_RECEIVE_WINDOW_INVALID);
        }

        long windowSeconds = Duration.between(startUtc, endUtc).getSeconds();
        if (serviceSeconds > windowSeconds) {
            throw new BusinessException(ErrorCode.TASK_SERVICE_DURATION_INVALID);
        }

        return new ReceiveWindow(startUtc, endUtc);
    }

    @Transactional
    public Task createTask(TaskCreateRequest request) {
        LoginUser loginUser = currentAccount.getLoginUser();
        long warehouseId = resolveTaskWarehouseId(loginUser, request.warehouseId());

        Store store = lockEnabledStore(request.storeId());
        lockEnabledWarehouse(warehouseId);

        LocalTime start = request.receiveWindowStart();
        LocalTime end = request.receiveWindowEnd();

        if (start == null && end == null) {
            start = store.getDefaultReceiveStart();
            end = store.getDefaultReceiveEnd();
        }

        // 取服务时长
        Integer serviceSeconds = request.serviceDurationSeconds();
        if (serviceSeconds == null) {
            serviceSeconds = store.getDefaultServiceDurationSeconds();
        }

        ReceiveWindow window = resolveReceiveWindow(request.businessDate(), start, end, serviceSeconds);

        String externalTaskNo = request.externalTaskNo();
        if (externalTaskNo != null) {
            externalTaskNo = externalTaskNo.strip();
            if (externalTaskNo.isEmpty()) {
                externalTaskNo = null;
            }
        }

        Task task = new Task();
        task.setWarehouseId(warehouseId);
        task.setStoreId(store.getId());
        task.setBusinessDate(request.businessDate());
        task.setExternalTaskNo(externalTaskNo);
        task.setSourceType("manual");

        task.setStoreNameSnapshot(store.getName());
        task.setDeliveryAddress(store.getAddress());
        task.setLongitude(store.getLongitude());
        task.setLatitude(store.getLatitude());

        task.setWeightKg(request.weightKg());
        task.setVolumeM3(request.volumeM3());
        task.setReceiveWindowStart(window.startUtc());
        task.setReceiveWindowEnd(window.endUtc());
        task.setServiceDurationSeconds(serviceSeconds);
        task.setRemark(request.remark());
        task.setCreatedBy(loginUser.getId());
        task.setUpdatedBy(loginUser.getId());

        try {
            if (taskMapper.insert(task) != 1 || task.getId() == null) {
                throw new IllegalStateException("新增配送任务失败");
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.TASK_EXTERNAL_NO_DUPLICATE, e);
        }

        Task saved = taskMapper.getTaskById(task.getId());
        if (saved == null) {
            throw new IllegalStateException("新增配送任务后无法读取记录");
        }
        return saved;

    }

    public Task getTask(Long id) {
        LoginUser loginUser = currentAccount.getLoginUser();

        if (id == null || id <= 0) {
            throw new BusinessException(ErrorCode.TASK_ID_INVALID);
        }

        Task task = taskMapper.getTaskById(id);
        if (task == null) {
            throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
        }

        // 检查访问权限
        if ("system_admin".equals(loginUser.getRole())) return task;

        boolean warehouseRole = "warehouse_admin".equals(loginUser.getRole()) || "dispatcher".equals(loginUser.getRole());
        Long ownWarehouseId = loginUser.getWarehouseId();

        if (warehouseRole && ownWarehouseId != null && ownWarehouseId.equals(task.getWarehouseId())) return task;

        throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }

    public PageResponse<TaskResponse> getTaskPage(Long warehouseId, LocalDate businessDate, String status, Integer page, Integer size) {
        if (page < 1) {
            throw new BusinessException(ErrorCode.PAGE_NUMBER_INVALID);
        }
        if (size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.PAGE_SIZE_INVALID);
        }
        if (warehouseId != null && warehouseId <= 0) {
            throw new BusinessException(ErrorCode.WAREHOUSE_ID_INVALID);
        }

        LoginUser loginUser = currentAccount.getLoginUser();
        Long queryWarehouseId = warehouseId;

        if (!"system_admin".equals(loginUser.getRole())) {
            boolean warehouseRole = "warehouse_admin".equals(loginUser.getRole())
                    || "dispatcher".equals(loginUser.getRole());
            Long ownWarehouseId = loginUser.getWarehouseId();

            if (!warehouseRole || ownWarehouseId == null || ownWarehouseId <= 0) {
                throw new BusinessException(ErrorCode.ACCESS_DENIED);
            }
            if (warehouseId != null && !warehouseId.equals(ownWarehouseId)) {
                throw new BusinessException(ErrorCode.ACCESS_DENIED);
            }

            queryWarehouseId = ownWarehouseId;
        }

        String queryStatus = status == null || status.isBlank() ? null : status.strip();
        long offset = (page - 1L) * size;

        long total = taskMapper.countByCondition(queryWarehouseId, businessDate, queryStatus);
        List<TaskResponse> records = taskMapper.selectPage(
                queryWarehouseId, businessDate, queryStatus, offset, size
        ).stream().map(TaskResponse::from).toList();

        long totalPages = (long) Math.ceilDiv(total, size);
        return new PageResponse<>(records, total, page, size, totalPages);
    }

    @Transactional
    public Task updateTask(Long id, TaskUpdateRequest request) {
        Task existing = getTask(id);
        String currentStatus = existing.getStatus();

        if (!"pending_ready".equals(currentStatus) && !"ready".equals(currentStatus)) {
            throw new BusinessException(ErrorCode.TASK_NOT_EDITABLE);
        }

        if (!existing.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        ReceiveWindow window = resolveReceiveWindow(
                request.businessDate(),
                request.receiveWindowStart(),
                request.receiveWindowEnd(),
                request.serviceDurationSeconds()
        );

        // 先比较，再修改existing，避免覆盖原值。
        boolean storeChanged = !existing.getStoreId().equals(request.storeId());
        boolean deliveryChanged = storeChanged
                || !existing.getBusinessDate().equals(request.businessDate())
                || existing.getWeightKg().compareTo(request.weightKg()) != 0
                || existing.getVolumeM3().compareTo(request.volumeM3()) != 0
                || !existing.getReceiveWindowStart().equals(window.startUtc())
                || !existing.getReceiveWindowEnd().equals(window.endUtc())
                || !existing.getServiceDurationSeconds().equals(request.serviceDurationSeconds());

        boolean remarkChanged = !Objects.equals(existing.getRemark(), request.remark());
        if (!deliveryChanged && !remarkChanged) return existing;

        if (storeChanged) {
            Store newStore = lockEnabledStore(request.storeId());
            existing.setStoreId(newStore.getId());
            existing.setStoreNameSnapshot(newStore.getName());
            existing.setDeliveryAddress(newStore.getAddress());
            existing.setLongitude(newStore.getLongitude());
            existing.setLatitude(newStore.getLatitude());
        }

        existing.setBusinessDate(request.businessDate());
        existing.setWeightKg(request.weightKg());
        existing.setVolumeM3(request.volumeM3());
        existing.setReceiveWindowStart(window.startUtc());
        existing.setReceiveWindowEnd(window.endUtc());
        existing.setServiceDurationSeconds(request.serviceDurationSeconds());
        existing.setRemark(request.remark());
        existing.setUpdatedBy(currentAccount.getLoginUser().getId());

        if (deliveryChanged) existing.setStatus("pending_ready");

        // Mapper 用原版本匹配记录，更新成功后由 SQL 递增版本。
        if (taskMapper.updateTask(existing) != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        return getTask(id);
    }

    @Transactional
    public Task markReady(Long id, TaskReadyRequest request) {
        Task task = getTask(id);

        if (!task.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        if (!"pending_ready".equals(task.getStatus())) {
            throw new BusinessException(ErrorCode.TASK_CANNOT_MARK_READY);
        }

        long updatedBy = currentAccount.getLoginUser().getId();
        if (taskMapper.markReady(id, request.version(), updatedBy) != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        if (operationLogMapper.insertTaskStatusChange(updatedBy, task, "task_ready", "ready") != 1) {
            throw new IllegalStateException("写入任务备齐日志失败");
        }

        return getTask(id);
    }

    @Transactional
    public Task cancelTask(Long id, TaskCancelRequest request) {
        Task task = getTask(id);

        if (!task.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        String status = task.getStatus();
        if (!"pending_ready".equals(status) && !"ready".equals(status)) {
            throw new BusinessException(ErrorCode.TASK_CANNOT_CANCEL);
        }

        long operatorId = currentAccount.getLoginUser().getId();
        int rows = taskMapper.cancelTask(
                id, request.version(), request.reason().strip(), operatorId
        );

        if (rows != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        if (operationLogMapper.insertTaskStatusChange(operatorId, task, "task_cancel", "cancelled") != 1) {
            throw new IllegalStateException("写入任务取消日志失败");
        }

        return getTask(id);
    }

    @Transactional
    public void deleteTask(Long id, Integer version) {
        if (version == null || version < 1) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT);
        }

        Task task = getTask(id);

        if (!task.getVersion().equals(version)) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        boolean pending = "pending_ready".equals(task.getStatus());
        // cancelledBeforeAssignment 表示这条任务是在待备齐或已备齐时取消的
        boolean cancelledBeforeAssignment = "cancelled".equals(task.getStatus())
                && ("pending_ready".equals(task.getCancelledFromStatus())
                || "ready".equals(task.getCancelledFromStatus()));

        boolean hasPlanningOrAssignment = !Boolean.FALSE.equals(task.getPlanningSubmitted())
                || task.getBatchId() != null
                || task.getRouteId() != null;

        if ((!pending && !cancelledBeforeAssignment) || hasPlanningOrAssignment) {
            throw new BusinessException(ErrorCode.TASK_CANNOT_DELETE);
        }

        // 删除并写日志
        long actorId = currentAccount.getLoginUser().getId();

        if (taskMapper.deleteTask(id, version) != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        if (operationLogMapper.insertTaskDelete(actorId, task) != 1) {
            throw new IllegalStateException("写入配送任务删除日志失败");
        }
    }
}
