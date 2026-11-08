package com.leeyne.logistics.dto.response;

import java.util.List;

public record TaskImportConfirmResponse(
        long warehouseId,
        int totalRows,
        int importedRows,
        List<TaskImportError> errors
) {}