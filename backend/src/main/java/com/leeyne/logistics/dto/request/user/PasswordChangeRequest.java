package com.leeyne.logistics.dto.request.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordChangeRequest(
        @NotBlank(message = "{validation.required}")
        String oldPassword,

        @NotBlank(message = "{validation.required}")
        @Size(min = 6, max = 64, message = "{auth.password.length}")
        String newPassword,

        @NotBlank(message = "{validation.required}")
        String confirmPassword
) {
    @Override
    public String toString() {
        return "PasswordChangeRequest[REDACTED]";
    }
}