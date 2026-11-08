package com.leeyne.logistics.dto.response;

import java.util.List;

public record TaskImportPreviewResponse(
        long warehouseId,
        int totalRows,
        int validRows,
        boolean canImport,
        List<TaskImportError> errors
) {
}