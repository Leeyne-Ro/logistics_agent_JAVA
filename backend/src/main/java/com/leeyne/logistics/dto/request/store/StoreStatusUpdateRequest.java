package com.leeyne.logistics.dto.request.store;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record StoreStatusUpdateRequest(
        @NotNull(message = "{store.enabled.required}")
        Boolean enabled,

        @NotNull(message = "{validation.version.required}")
        @Min(value = 1, message = "{validation.version.min}")
        Integer version
) {
}
