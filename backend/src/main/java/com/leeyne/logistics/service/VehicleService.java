package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.query.VehicleQueryResult;
import com.leeyne.logistics.dto.request.VehicleCreateRequest;
import com.leeyne.logistics.dto.request.VehicleStatusUpdateRequest;
import com.leeyne.logistics.dto.request.VehicleUpdateRequest;
import com.leeyne.logistics.dto.response.VehicleResponse;
import com.leeyne.logistics.entity.Vehicle;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.VehicleMapper;
import com.leeyne.logistics.mapper.WarehouseMapper;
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

    public VehicleService(VehicleMapper vehicleMapper, WarehouseMapper warehouseMapper) {
        this.vehicleMapper = vehicleMapper;
        this.warehouseMapper = warehouseMapper;
    }

    public VehicleQueryResult getVehicleDetailById(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(ErrorCode.VEHICLE_ID_INVALID);
        }

        VehicleQueryResult result = vehicleMapper.getVehicleDetailById(id);

        if (result == null) {
            throw new BusinessException(ErrorCode.VEHICLE_NOT_FOUND);
        }

        return result;
    }

    @Transactional
    public VehicleQueryResult createVehicle(VehicleCreateRequest request) {
        // 检查所属仓库
        if (warehouseMapper.getWarehouseById(request.warehouseId()) == null) {
            throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
        }

        String plateNumber = request.plateNumber().strip().toUpperCase(Locale.ROOT);

        if (vehicleMapper.countByPlateNumber(plateNumber, null) > 0) {
            throw new BusinessException(ErrorCode.VEHICLE_PLATE_DUPLICATE);
        }

        Vehicle vehicle = new Vehicle();
        vehicle.setPlateNumber(plateNumber);
        vehicle.setWarehouseId(request.warehouseId());
        vehicle.setCapacityVolumeM3(request.capacityVolumeM3());
        vehicle.setCapacityWeightKg(request.capacityWeightKg());
        vehicle.setRemark(request.remark());

        try {
            int row = vehicleMapper.insert(vehicle);
            if (row != 1) {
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

        String keyword = plateNumber == null ? null : plateNumber.strip().toUpperCase(Locale.ROOT);

        long offset = (page - 1L) * size;

        long total = vehicleMapper.countByCondition(keyword, warehouseId, enabled);

        List<VehicleQueryResult> vehicles = vehicleMapper.selectPage(keyword, warehouseId, enabled, offset, size);

        List<VehicleResponse> records = vehicles.stream().map(VehicleResponse::from).toList();

        long totalPages = total / size + (total % size == 0 ? 0 : 1);

        return new PageResponse<>(records, total, page, size, totalPages);
    }

    @Transactional
    public VehicleQueryResult updateVehicle(Long id, VehicleUpdateRequest request) {
        if (id == null || id <= 0) {
            throw new BusinessException(ErrorCode.VEHICLE_ID_INVALID);
        }

        Vehicle existing = vehicleMapper.getVehicleById(id);

        if (existing == null) {
            throw new BusinessException(ErrorCode.VEHICLE_NOT_FOUND);
        }

        if (!existing.getVersion().equals(request.version())) {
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
            int rows = vehicleMapper.updateVehicleInfo(vehicle);

            if (rows != 1) {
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

        if (!vehicle.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        if (Objects.equals(vehicle.getEnabled(), request.enabled())) {
            return getVehicleDetailById(id);
        }

        int rows = vehicleMapper.updateEnabled(id, request.enabled(), request.version());

        if (rows != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        return getVehicleDetailById(id);
    }



}
