package com.leeyne.logistics.dto.response;

import com.leeyne.logistics.entity.PlanningJob;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

public record PlanningJobListItem(
        Long jobId,
        Long warehouseId,
        LocalDate businessDate,
        Long requestedBy,
        Integer taskCount,
        OffsetDateTime plannedDepartureAt,
        String status,
        OffsetDateTime createdAt
) {
    public static PlanningJobListItem from(PlanningJob job) {
        return new PlanningJobListItem(
                job.getId(),
                job.getWarehouseId(),
                job.getBusinessDate(),
                job.getRequestedBy(),
                job.getTaskCount(),
                job.getPlannedDepartureAt().atOffset(ZoneOffset.UTC),
                job.getStatus(),
                job.getCreatedAt().atOffset(ZoneOffset.UTC)
        );
    }
}
