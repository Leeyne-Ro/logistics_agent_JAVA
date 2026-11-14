package com.leeyne.logistics.dto.request.task;

public record TaskImportRow(
        long rowNumber,
        String externalTaskNo,
        String storeCode,
        String businessDate,
        String weightKg,
        String volumeM3,
        String receiveWindowStart,
        String receiveWindowEnd,
        String serviceDurationSeconds,
        String remark
) {
}