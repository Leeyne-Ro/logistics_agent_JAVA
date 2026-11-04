package com.leeyne.logistics.dto.response;

import com.leeyne.logistics.dto.query.UserQueryResult;

import java.time.LocalDateTime;

public record UserResponse(
        Long id,
        String displayCode,
        String username,
        String name,
        String phone,
        String role,
        Long warehouseId,
        String warehouseName,
        Boolean enabled,
        Integer version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static UserResponse from(UserQueryResult result) {
        return new UserResponse(
                result.getId(),
                "FAFUUS10389085405%04d".formatted(result.getId()),
                result.getUsername(),
                result.getName(),
                result.getPhone(),
                result.getRole(),
                result.getWarehouseId(),
                result.getWarehouseName(),
                result.getEnabled(),
                result.getVersion(),
                result.getCreatedAt(),
                result.getUpdatedAt()
        );
    }

}
