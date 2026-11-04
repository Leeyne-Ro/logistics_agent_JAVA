package com.leeyne.logistics.dto;

import com.leeyne.logistics.dto.query.UserQueryResult;
import com.leeyne.logistics.entity.User;

import java.time.LocalDateTime;

public record UserResponse(
        Long id,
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
