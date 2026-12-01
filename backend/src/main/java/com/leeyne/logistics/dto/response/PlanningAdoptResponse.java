package com.leeyne.logistics.dto.response;

import com.leeyne.logistics.entity.DispatchBatch;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

public record PlanningAdoptResponse(
        Long batchId,
        String batchNo,
        String status,
        OffsetDateTime adoptedAt
) {
    public static PlanningAdoptResponse from(DispatchBatch batch) {
        return new PlanningAdoptResponse(
                batch.getId(),
                batch.getBatchNo(),
                batch.getStatus(),
                batch.getAdoptedAt().atOffset(ZoneOffset.UTC)
        );
    }
}