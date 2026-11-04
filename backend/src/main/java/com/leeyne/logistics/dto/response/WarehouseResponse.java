package com.leeyne.logistics.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import com.leeyne.logistics.entity.Warehouse;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Schema(description = "仓库信息响应")
public record WarehouseResponse(
        Long id,
        String displayCode,
        String name,
        String address,
        BigDecimal longitude,
        BigDecimal latitude,
        Boolean enabled,
        String remark,
        Integer version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static WarehouseResponse from(Warehouse warehouse) {
        return new WarehouseResponse(
                warehouse.getId(),
                "FAFUWH10389085405%04d".formatted(warehouse.getId()),
                warehouse.getName(),
                warehouse.getAddress(),
                warehouse.getLongitude(),
                warehouse.getLatitude(),
                warehouse.getEnabled(),
                warehouse.getRemark(),
                warehouse.getVersion(),
                warehouse.getCreatedAt(),
                warehouse.getUpdatedAt()
        );
    }
}
