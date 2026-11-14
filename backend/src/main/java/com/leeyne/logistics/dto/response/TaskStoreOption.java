package com.leeyne.logistics.dto.response;

import java.time.LocalTime;

public record TaskStoreOption(
        Long id,
        String displayCode,
        String name,
        LocalTime defaultReceiveStart,
        LocalTime defaultReceiveEnd,
        Integer defaultServiceDurationSeconds
) {
    public static TaskStoreOption from(StoreResponse store) {
        return new TaskStoreOption(store.id(), store.displayCode(), store.name(),
                store.defaultReceiveStart(), store.defaultReceiveEnd(), store.defaultServiceDurationSeconds());
    }
}
