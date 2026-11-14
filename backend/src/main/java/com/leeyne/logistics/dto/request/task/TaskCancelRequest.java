package com.leeyne.logistics.dto.request.task;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TaskCancelRequest(
        @NotBlank(message = "{validation.required}")
        @Size(max = 200, message = "{validation.text.max}")
        String reason,

        @NotNull(message = "{validation.version.required}")
        @Min(value = 1, message = "{validation.version.min}")
        Integer version
) {
}