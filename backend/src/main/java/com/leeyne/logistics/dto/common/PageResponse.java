package com.leeyne.logistics.dto.common;

import java.util.List;

public record PageResponse<T>(
        List<T> records,
        long total,
        int page,
        int size,
        long totalPages
) {
}
