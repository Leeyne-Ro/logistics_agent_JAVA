package com.leeyne.logistics.dto.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record VehicleCreateRequest(
        @NotBlank(message = "{validation.required}")
        @Size(max = 10, message = "{validation.text.max}")
        String plateNumber,

        @NotNull(message = "{vehicle.warehouse.required}")
        @Positive(message = "{WAREHOUSE_ID_INVALID}")
        Long warehouseId,

        @NotNull(message = "{vehicle.weight.required}")
        @Positive(message = "{validation.number.positive}")
        @Digits(integer = 7, fraction = 3, message = "{validation.number.digits}")
        BigDecimal capacityWeightKg,

        @NotNull(message = "{vehicle.volume.required}")
        @Positive(message = "{validation.number.positive}")
        @Digits(integer = 4, fraction = 6, message = "{validation.number.digits}")
        BigDecimal capacityVolumeM3,

        @Size(max = 200, message = "{validation.text.max}")
        String remark
) {
}
