package com.leeyne.logistics.dto.request.user;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UserUpdateRequest(
        @NotBlank(message = "{validation.required}")
        @Size(max = 64, message = "{validation.text.max}")
        String username,

        @NotBlank(message = "{validation.required}")
        @Size(max = 24, message = "{validation.text.max}")
        String name,

        @NotBlank(message = "{validation.required}")
        @Size(max = 11, message = "{validation.text.max}")
        String phone,

        @NotNull(message = "{validation.version.required}")
        @Min(value = 1, message = "{validation.version.min}")
        Integer version
) {}
