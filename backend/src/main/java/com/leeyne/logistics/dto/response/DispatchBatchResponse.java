package com.leeyne.logistics.dto.response;

import com.leeyne.logistics.entity.DispatchBatch;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

public record DispatchBatchResponse(
        Long id,
        String batchNo,
        Long warehouseId,
        String warehouseName,
        LocalDate businessDate,
        OffsetDateTime plannedDepartureAt,
        Integer routeCount,
        Integer taskCount,
        String status,
        String adoptedByName,
        OffsetDateTime adoptedAt
) {
    public static DispatchBatchResponse from(DispatchBatch batch) {
        return new DispatchBatchResponse(
                batch.getId(),
                batch.getBatchNo(),
                batch.getWarehouseId(),
                batch.getWarehouseName(),
                batch.getBusinessDate(),
                batch.getPlannedDepartureAt().atOffset(ZoneOffset.UTC),
                batch.getRouteCount(),
                batch.getTaskCount(),
                batch.getStatus(),
                batch.getAdoptedByName(),
                batch.getAdoptedAt().atOffset(ZoneOffset.UTC)
        );
    }
}