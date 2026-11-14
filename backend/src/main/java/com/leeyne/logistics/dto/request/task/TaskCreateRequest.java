package com.leeyne.logistics.dto.request.task;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public record TaskCreateRequest(
        @Positive(message = "{WAREHOUSE_ID_INVALID}")
        Long warehouseId,

        @NotNull(message = "{validation.required}")
        @Positive(message = "{STORE_ID_INVALID}")
        Long storeId,

        @NotNull(message = "{validation.required}")
        LocalDate businessDate,

        @Size(max = 64, message = "{validation.text.max}")
        String externalTaskNo,

        @NotNull(message = "{validation.required}")
        @Positive(message = "{validation.number.positive}")
        @Digits(integer = 7, fraction = 3,
                message = "{validation.number.digits}")
        BigDecimal weightKg,

        @NotNull(message = "{validation.required}")
        @Positive(message = "{validation.number.positive}")
        @Digits(integer = 4, fraction = 6,
                message = "{validation.number.digits}")
        BigDecimal volumeM3,

        @JsonFormat(pattern = "HH:mm:ss")
        LocalTime receiveWindowStart,

        @JsonFormat(pattern = "HH:mm:ss")
        LocalTime receiveWindowEnd,

        @Min(value = 0, message = "{validation.number.min}")
        @Max(value = 86399, message = "{validation.number.max}")
        Integer serviceDurationSeconds,

        @Size(max = 200, message = "{validation.text.max}")
        String remark
) {
}