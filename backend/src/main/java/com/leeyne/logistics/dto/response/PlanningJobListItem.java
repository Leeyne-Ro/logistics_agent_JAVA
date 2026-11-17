package com.leeyne.logistics.dto.response;

import com.leeyne.logistics.entity.PlanningJob;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

public record PlanningJobListItem(
        Long jobId,
        Long warehouseId,
        String warehouseName,
        LocalDate businessDate,
        Long requestedBy,
        String requestedByName,
        Integer taskCount,
        OffsetDateTime plannedDepartureAt,
        String status,
        OffsetDateTime createdAt,
        String errorMessage
) {
    public static PlanningJobListItem from(PlanningJob job, String errorMessage) {
        return new PlanningJobListItem(
                job.getId(),
                job.getWarehouseId(),
                job.getWarehouseName(),
                job.getBusinessDate(),
                job.getRequestedBy(),
                job.getRequestedByName(),
                job.getTaskCount(),
                job.getPlannedDepartureAt().atOffset(ZoneOffset.UTC),
                job.getStatus(),
                job.getCreatedAt().atOffset(ZoneOffset.UTC),
                errorMessage
        );
    }
}
