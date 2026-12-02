package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.request.task.TaskCancelRequest;
import com.leeyne.logistics.dto.request.task.TaskCreateRequest;
import com.leeyne.logistics.dto.request.task.TaskReadyRequest;
import com.leeyne.logistics.dto.request.task.TaskUpdateRequest;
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
    record ReceiveWindow(LocalDateTime startUtc, LocalDateTime endUtc) {}
    private final OperationLogMapper operationLogMapper;

    public TaskService(TaskMapper taskMapper, CurrentAccount currentAccount, WarehouseMapper warehouseMapper, StoreMapper storeMapper, OperationLogMapper operationLogMapper) {
        this.taskMapper = taskMapper;
        this.currentAccount = currentAccount;
        this.warehouseMapper = warehouseMapper;
        this.storeMapper = storeMapper;
        this.operationLogMapper = operationLogMapper;
    }

    static long resolveTaskWarehouseId(LoginUser loginUser, Long requestedWarehouseId) {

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
    static ReceiveWindow resolveReceiveWindow(LocalDate date, LocalTime start, LocalTime end, Integer serviceSeconds) {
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

        LocalTime receiveStart = request.receiveWindowStart();
        LocalTime receiveEnd = request.receiveWindowEnd();

        if (receiveStart == null && receiveEnd == null) {
            receiveStart = store.getDefaultReceiveStart();
            receiveEnd = store.getDefaultReceiveEnd();
        }

        // 取服务时长
        Integer serviceSeconds = request.serviceDurationSeconds();
        if (serviceSeconds == null) {
            serviceSeconds = store.getDefaultServiceDurationSeconds();
        }

        ReceiveWindow receiveWindow = resolveReceiveWindow(request.businessDate(), receiveStart, receiveEnd, serviceSeconds);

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
        task.setReceiveWindowStart(receiveWindow.startUtc());
        task.setReceiveWindowEnd(receiveWindow.endUtc());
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

        Task createdTask = taskMapper.getTaskById(task.getId());
        if (createdTask == null) {
            throw new IllegalStateException("新增配送任务后无法读取记录");
        }
        return createdTask;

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

        long totalTasks = taskMapper.countByCondition(queryWarehouseId, businessDate, queryStatus);
        List<TaskResponse> taskRecords = taskMapper.selectPage(
                queryWarehouseId, businessDate, queryStatus, offset, size
        ).stream().map(TaskResponse::from).toList();

        long totalPages = (long) Math.ceilDiv(totalTasks, size);
        return new PageResponse<>(taskRecords, totalTasks, page, size, totalPages);
    }

    @Transactional
    public Task updateTask(Long id, TaskUpdateRequest request) {
        Task existingTask = getTask(id);
        String currentStatus = existingTask.getStatus();

        if (!"pending_ready".equals(currentStatus) && !"ready".equals(currentStatus)) {
            throw new BusinessException(ErrorCode.TASK_NOT_EDITABLE);
        }

        if (!existingTask.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        ReceiveWindow receiveWindow = resolveReceiveWindow(
                request.businessDate(),
                request.receiveWindowStart(),
                request.receiveWindowEnd(),
                request.serviceDurationSeconds()
        );

        // 先比较，再修改existing，避免覆盖原值。
        boolean storeChanged = !existingTask.getStoreId().equals(request.storeId());
        boolean deliveryChanged = storeChanged
                || !existingTask.getBusinessDate().equals(request.businessDate())
                || existingTask.getWeightKg().compareTo(request.weightKg()) != 0
                || existingTask.getVolumeM3().compareTo(request.volumeM3()) != 0
                || !existingTask.getReceiveWindowStart().equals(receiveWindow.startUtc())
                || !existingTask.getReceiveWindowEnd().equals(receiveWindow.endUtc())
                || !existingTask.getServiceDurationSeconds().equals(request.serviceDurationSeconds());

        boolean remarkChanged = !Objects.equals(existingTask.getRemark(), request.remark());
        if (!deliveryChanged && !remarkChanged) return existingTask;

        if (storeChanged) {
            Store newStore = lockEnabledStore(request.storeId());
            existingTask.setStoreId(newStore.getId());
            existingTask.setStoreNameSnapshot(newStore.getName());
            existingTask.setDeliveryAddress(newStore.getAddress());
            existingTask.setLongitude(newStore.getLongitude());
            existingTask.setLatitude(newStore.getLatitude());
        }

        existingTask.setBusinessDate(request.businessDate());
        existingTask.setWeightKg(request.weightKg());
        existingTask.setVolumeM3(request.volumeM3());
        existingTask.setReceiveWindowStart(receiveWindow.startUtc());
        existingTask.setReceiveWindowEnd(receiveWindow.endUtc());
        existingTask.setServiceDurationSeconds(request.serviceDurationSeconds());
        existingTask.setRemark(request.remark());
        existingTask.setUpdatedBy(currentAccount.getLoginUser().getId());

        if (deliveryChanged) existingTask.setStatus("pending_ready");

        if (taskMapper.updateTask(existingTask) != 1) {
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

        long cancelledByUserId = currentAccount.getLoginUser().getId();

        if (taskMapper.cancelTask(
                id, request.version(), request.reason().strip(), cancelledByUserId
        ) != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        if (operationLogMapper.insertTaskStatusChange(cancelledByUserId, task, "task_cancel", "cancelled") != 1) {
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

        if (!task.canDelete()) {
            throw new BusinessException(ErrorCode.TASK_CANNOT_DELETE);
        }

        // 删除并写日志
        if (taskMapper.deleteTask(id, version) != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        if (operationLogMapper.insertTaskDelete(currentAccount.getLoginUser().getId(), task) != 1) {
            throw new IllegalStateException("写入配送任务删除日志失败");
        }
    }
}
