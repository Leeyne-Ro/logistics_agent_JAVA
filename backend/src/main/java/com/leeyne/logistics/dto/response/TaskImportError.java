package com.leeyne.logistics.dto.response;

public record TaskImportError(
        long rowNumber,
        String field,
        String code,
        String message
) {
}