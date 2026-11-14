package com.leeyne.logistics.dto.request.vehicle;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record VehicleStatusUpdateRequest(
        @NotNull(message = "{vehicle.enabled.required}")
        Boolean enabled,

        @NotNull(message = "{validation.version.required}")
        @Min(value = 1, message = "{validation.version.min}")
        Integer version
) {
}
