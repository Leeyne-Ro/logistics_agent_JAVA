package com.leeyne.logistics.dto.response;

public record CsrfResponse(
        String headerName,
        String parameterName,
        String token
) {
}
