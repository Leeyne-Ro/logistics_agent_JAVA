package com.leeyne.logistics.dto.response;

import com.leeyne.logistics.dto.query.VehicleQueryResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record VehicleResponse(
        Long id,
        String displayCode,
        String plateNumber,
        Long warehouseId,
        String warehouseName,
        BigDecimal capacityWeightKg,
        BigDecimal capacityVolumeM3,
        Boolean enabled,
        String remark,
        Integer version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static VehicleResponse from(VehicleQueryResult result) {
        return new VehicleResponse(
                result.getId(),
                "FAFUVH10389085405%04d".formatted(result.getId()),
                result.getPlateNumber(),
                result.getWarehouseId(),
                result.getWarehouseName(),
                result.getCapacityWeightKg(),
                result.getCapacityVolumeM3(),
                result.getEnabled(),
                result.getRemark(),
                result.getVersion(),
                result.getCreatedAt(),
                result.getUpdatedAt()
        );
    }
}
