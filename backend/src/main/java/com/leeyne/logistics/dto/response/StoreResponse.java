package com.leeyne.logistics.dto.response;

import com.leeyne.logistics.entity.Store;
import com.leeyne.logistics.util.StoreDisplayCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

public record StoreResponse(
        Long id,
        String displayCode,
        String name,
        String address,
        BigDecimal longitude,
        BigDecimal latitude,
        LocalTime defaultReceiveStart,
        LocalTime defaultReceiveEnd,
        Integer defaultServiceDurationSeconds,
        Boolean enabled,
        String remark,
        Integer version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static StoreResponse from(Store result) {
        return new StoreResponse(
                result.getId(),
                StoreDisplayCode.format(result.getId()),
                result.getName(),
                result.getAddress(),
                result.getLongitude(),
                result.getLatitude(),
                result.getDefaultReceiveStart(),
                result.getDefaultReceiveEnd(),
                result.getDefaultServiceDurationSeconds(),
                result.getEnabled(),
                result.getRemark(),
                result.getVersion(),
                result.getCreatedAt(),
                result.getUpdatedAt()
        );
    }
}
