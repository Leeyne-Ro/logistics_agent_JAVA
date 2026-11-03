package com.leeyne.logistics.dto;

import com.leeyne.logistics.entity.User;

import java.time.LocalDateTime;

public record UserResponse(
        Long id,
        String username,
        String name,
        String phone,
        String role,
        Long warehouseId,
        Boolean enabled,
        Integer version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getUsername(),
                user.getName(),
                user.getPhone(),
                user.getRole(),
                user.getWarehouseId(),
                user.getEnabled(),
                user.getVersion(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }

}
