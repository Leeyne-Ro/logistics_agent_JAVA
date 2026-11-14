package com.leeyne.logistics.dto.request.task;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record TaskReadyRequest(
        @NotNull(message = "{validation.version.required}")
        @Min(value = 1, message = "{validation.version.min}")
        Integer version
) {
}