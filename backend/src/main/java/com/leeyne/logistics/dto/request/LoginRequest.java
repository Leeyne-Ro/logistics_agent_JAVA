package com.leeyne.logistics.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "{auth.username.required}")
        @Size(max = 64, message = "{validation.text.max}")
        String username,

        @NotBlank(message = "{auth.password.required}")
        String password
) {
    @Override
    public String toString() {
        return "LoginRequest[credentials=REDACTED]";
    }
}
