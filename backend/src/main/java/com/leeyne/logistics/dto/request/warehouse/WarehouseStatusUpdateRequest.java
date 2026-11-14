package com.leeyne.logistics.dto.request.warehouse;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record WarehouseStatusUpdateRequest(
        @NotNull(message = "{warehouse.enabled.required}")
        Boolean enabled,

        @NotNull(message = "{validation.version.required}")
        @Min(value = 1, message = "{validation.version.min}")
        Integer version
) {
}
