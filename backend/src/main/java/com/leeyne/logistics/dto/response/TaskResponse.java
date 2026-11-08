package com.leeyne.logistics.dto.response;

import com.leeyne.logistics.entity.Task;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public record TaskResponse(
        Long id,
        String displayCode,
        Long warehouseId,
        String warehouseName,
        Long storeId,
        LocalDate businessDate,
        String externalTaskNo,
        String sourceType,
        String storeNameSnapshot,
        String deliveryAddress,
        BigDecimal longitude,
        BigDecimal latitude,
        BigDecimal weightKg,
        BigDecimal volumeM3,
        OffsetDateTime receiveWindowStart,
        OffsetDateTime receiveWindowEnd,
        Integer serviceDurationSeconds,
        String status,
        String remark,
        boolean deletable,
        String cancelReason,
        Long cancelledBy,
        String cancelledByUsername,
        String cancelledByName,
        OffsetDateTime cancelledAt,
        Integer version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter CODE_TIME = DateTimeFormatter.ofPattern("yyMMddHHmmss", Locale.ROOT);

    private static OffsetDateTime toShanghaiTime(LocalDateTime utcTime) {
        return utcTime.atOffset(ZoneOffset.UTC)
                .atZoneSameInstant(SHANGHAI)
                .toOffsetDateTime();
    }

    public static TaskResponse from(Task task) {
        OffsetDateTime createdAt = toShanghaiTime(task.getCreatedAt());
        String displayCode = "FAFUTK" + createdAt.format(CODE_TIME) + String.format(Locale.ROOT, "%04d", task.getId());
        return new TaskResponse(
                task.getId(),
                displayCode,
                task.getWarehouseId(),
                task.getWarehouseName(),
                task.getStoreId(),
                task.getBusinessDate(),
                task.getExternalTaskNo(),
                task.getSourceType(),
                task.getStoreNameSnapshot(),
                task.getDeliveryAddress(),
                task.getLongitude(),
                task.getLatitude(),
                task.getWeightKg(),
                task.getVolumeM3(),
                toShanghaiTime(task.getReceiveWindowStart()),
                toShanghaiTime(task.getReceiveWindowEnd()),
                task.getServiceDurationSeconds(),
                task.getStatus(),
                task.getRemark(),
                task.canDelete(),
                task.getCancelReason(),
                task.getCancelledBy(),
                task.getCancelledByUsername(),
                task.getCancelledByName(),
                task.getCancelledAt() == null ? null : toShanghaiTime(task.getCancelledAt()),
                task.getVersion(),
                createdAt,
                toShanghaiTime(task.getUpdatedAt())
        );
    }
}
