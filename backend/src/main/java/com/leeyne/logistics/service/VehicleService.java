package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.query.VehicleQueryResult;
import com.leeyne.logistics.dto.request.vehicle.VehicleCreateRequest;
import com.leeyne.logistics.dto.request.vehicle.VehicleStatusUpdateRequest;
import com.leeyne.logistics.dto.request.vehicle.VehicleUpdateRequest;
import com.leeyne.logistics.dto.response.VehicleResponse;
import com.leeyne.logistics.entity.Vehicle;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.VehicleMapper;
import com.leeyne.logistics.mapper.WarehouseMapper;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.security.LoginUser;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
public class VehicleService {
    private final VehicleMapper vehicleMapper;
    private final WarehouseMapper warehouseMapper;
    private final CurrentAccount currentAccount;

    public VehicleService(VehicleMapper vehicleMapper, WarehouseMapper warehouseMapper, CurrentAccount currentAccount) {
        this.vehicleMapper = vehicleMapper;
        this.warehouseMapper = warehouseMapper;
        this.currentAccount = currentAccount;
    }

    public VehicleQueryResult getVehicleDetailById(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(ErrorCode.VEHICLE_ID_INVALID);
        }

        VehicleQueryResult vehicleDetail = vehicleMapper.getVehicleDetailById(id);

        if (vehicleDetail == null) {
            throw new BusinessException(ErrorCode.VEHICLE_NOT_FOUND);
        }
        checkVehicleManagementPermission(vehicleDetail.getWarehouseId());

        return vehicleDetail;
    }

    @Transactional
    public VehicleQueryResult createVehicle(VehicleCreateRequest request) {

        LoginUser loginUser = currentAccount.getLoginUser();
        Long targetWarehouseId;

        if ("system_admin".equals(loginUser.getRole())) {
            targetWarehouseId = request.warehouseId();
        } else if ("warehouse_admin".equals(loginUser.getRole()) && loginUser.getWarehouseId() != null) {

            if (request.warehouseId() != null && !request.warehouseId().equals(loginUser.getWarehouseId())) {
                throw new BusinessException(ErrorCode.ACCESS_DENIED);
            }

            targetWarehouseId = loginUser.getWarehouseId();
        } else {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        if (targetWarehouseId == null || targetWarehouseId <= 0) {
            throw new BusinessException(ErrorCode.WAREHOUSE_ID_INVALID);
        }

        // 检查所属仓库
        if (warehouseMapper.getWarehouseById(targetWarehouseId) == null) {
            throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
        }

        String plateNumber = request.plateNumber().strip().toUpperCase(Locale.ROOT);

        if (vehicleMapper.countByPlateNumber(plateNumber, null) > 0) {
            throw new BusinessException(ErrorCode.VEHICLE_PLATE_DUPLICATE);
        }

        Vehicle vehicle = new Vehicle();
        vehicle.setPlateNumber(plateNumber);
        vehicle.setWarehouseId(targetWarehouseId);
        vehicle.setCapacityVolumeM3(request.capacityVolumeM3());
        vehicle.setCapacityWeightKg(request.capacityWeightKg());
        vehicle.setRemark(request.remark());

        try {
            int insertedRows = vehicleMapper.insert(vehicle);
            if (insertedRows != 1) {
                throw new IllegalStateException("新增车辆异常");
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.VEHICLE_PLATE_DUPLICATE, e);
        }

        return getVehicleDetailById(vehicle.getId());
    }

    public PageResponse<VehicleResponse> getVehiclePage(
            String plateNumber,
            Long warehouseId,
            Boolean enabled,
            int page,
            int size
    ) {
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
        Long queryWarehouseId;

        if ("system_admin".equals(loginUser.getRole())) {
            queryWarehouseId = warehouseId;
        } else if ("warehouse_admin".equals(loginUser.getRole()) && loginUser.getWarehouseId() != null) {

            if (warehouseId != null && !warehouseId.equals(loginUser.getWarehouseId())) {
                throw new BusinessException(ErrorCode.ACCESS_DENIED);
            }

            queryWarehouseId = loginUser.getWarehouseId();
        } else {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        String keyword = plateNumber == null ? null : plateNumber.strip().toUpperCase(Locale.ROOT);

        long offset = (page - 1L) * size;
        long totalVehicles = vehicleMapper.countByCondition(keyword, queryWarehouseId, enabled);

        List<VehicleQueryResult> vehicles = vehicleMapper.selectPage(keyword, queryWarehouseId, enabled, offset, size);

        List<VehicleResponse> vehicleRecords = vehicles.stream().map(VehicleResponse::from).toList();

        long totalPages = totalVehicles / size + (totalVehicles % size == 0 ? 0 : 1);

        return new PageResponse<>(vehicleRecords, totalVehicles, page, size, totalPages);
    }

    @Transactional
    public VehicleQueryResult updateVehicle(Long id, VehicleUpdateRequest request) {
        if (id == null || id <= 0) {
            throw new BusinessException(ErrorCode.VEHICLE_ID_INVALID);
        }

        Vehicle existingVehicle = vehicleMapper.getVehicleById(id);

        if (existingVehicle == null) {
            throw new BusinessException(ErrorCode.VEHICLE_NOT_FOUND);
        }
        checkVehicleManagementPermission(existingVehicle.getWarehouseId());

        if (!existingVehicle.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        String plateNumber = request.plateNumber().strip().toUpperCase(Locale.ROOT);

        if (vehicleMapper.countByPlateNumber(plateNumber, id) > 0) {
            throw new BusinessException(ErrorCode.VEHICLE_PLATE_DUPLICATE);
        }

        Vehicle vehicle = new Vehicle();
        vehicle.setId(id);
        vehicle.setPlateNumber(plateNumber);
        vehicle.setCapacityWeightKg(request.capacityWeightKg());
        vehicle.setCapacityVolumeM3(request.capacityVolumeM3());
        vehicle.setRemark(request.remark());
        vehicle.setVersion(request.version());

        try {
            int updatedRows = vehicleMapper.updateVehicleInfo(vehicle);

            if (updatedRows != 1) {
                throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.VEHICLE_PLATE_DUPLICATE, e);
        }

        return getVehicleDetailById(id);
    }

    @Transactional
    public VehicleQueryResult updateVehicleStatus(Long id, VehicleStatusUpdateRequest request) {
        if (id == null || id <= 0) {
            throw new BusinessException(ErrorCode.VEHICLE_ID_INVALID);
        }

        Vehicle vehicle = vehicleMapper.getVehicleById(id);

        if (vehicle == null) {
            throw new BusinessException(ErrorCode.VEHICLE_NOT_FOUND);
        }
        checkVehicleManagementPermission(vehicle.getWarehouseId());

        if (!vehicle.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        if (Objects.equals(vehicle.getEnabled(), request.enabled())) {
            return getVehicleDetailById(id);
        }

        int updatedRows = vehicleMapper.updateEnabled(id, request.enabled(), request.version());

        if (updatedRows != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        return getVehicleDetailById(id);
    }

    private void checkVehicleManagementPermission(Long warehouseId) {
        LoginUser loginUser = currentAccount.getLoginUser();

        if ("system_admin".equals(loginUser.getRole())) return;

        if ("warehouse_admin".equals(loginUser.getRole())
                && loginUser.getWarehouseId() != null
                && Objects.equals(loginUser.getWarehouseId(), warehouseId)) {
            return;
        }

        throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }

}
