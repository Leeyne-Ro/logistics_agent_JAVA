package com.leeyne.logistics.dto.response;

import com.leeyne.logistics.entity.PlanningJob;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

public record PlanningSubmitResponse(
        Long jobId,
        String status,
        OffsetDateTime createdAt
) {
    public static PlanningSubmitResponse from(PlanningJob job) {
        return new PlanningSubmitResponse(
                job.getId(),
                job.getStatus(),
                job.getCreatedAt().atOffset(ZoneOffset.UTC)
        );
    }
}
