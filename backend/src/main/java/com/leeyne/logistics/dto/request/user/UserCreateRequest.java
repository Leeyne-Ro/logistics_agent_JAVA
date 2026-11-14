package com.leeyne.logistics.dto.request.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Schema(description = "新增用户请求")
public record UserCreateRequest(
        @NotBlank(message = "{validation.required}")
        @Size(max = 64, message = "{validation.text.max}")
        String username,

        @NotBlank(message = "{validation.required}")
        @Size(max = 24, message = "{validation.text.max}")
        String name,

        @NotBlank(message = "{validation.required}")
        @Size(max = 11, message = "{validation.text.max}")
        String phone,

        @NotBlank(message = "{validation.required}")
        @Pattern(
                regexp = "system_admin|warehouse_admin|dispatcher|driver",
                message = "{user.role.invalid}"
        )
        String role,

        @Positive(message = "{WAREHOUSE_ID_INVALID}")
        Long warehouseId
) {}
