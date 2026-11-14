package com.leeyne.logistics.dto.request.store;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalTime;

public record StoreUpdateRequest(
        @NotBlank(message = "{validation.required}")
        @Size(max = 100, message = "{validation.text.max}")
        String name,

        @NotBlank(message = "{validation.required}")
        @Size(max = 255, message = "{validation.text.max}")
        String address,

        @NotNull(message = "{validation.value.required}")
        @DecimalMin(value = "-180", message = "{validation.number.min}")
        @DecimalMax(value = "180", message = "{validation.number.max}")
        @Digits(integer = 3, fraction = 7, message = "{validation.number.digits}")
        BigDecimal longitude,

        @NotNull(message = "{validation.value.required}")
        @DecimalMin(value = "-90", message = "{validation.number.min}")
        @DecimalMax(value = "90", message = "{validation.number.max}")
        @Digits(integer = 3, fraction = 7, message = "{validation.number.digits}")
        BigDecimal latitude,

        @JsonFormat(pattern = "HH:mm:ss")
        LocalTime defaultReceiveStart,

        @JsonFormat(pattern = "HH:mm:ss")
        LocalTime defaultReceiveEnd,

        @Min(value = 0, message = "{validation.number.min}")
        @Max(value = 86399, message = "{validation.number.max}")
        Integer defaultServiceDurationSeconds,

        @Size(max = 200, message = "{validation.text.max}")
        String remark,

        @NotNull(message = "{validation.version.required}")
        @Min(value = 1, message = "{validation.version.min}")
        Integer version
) {
}
