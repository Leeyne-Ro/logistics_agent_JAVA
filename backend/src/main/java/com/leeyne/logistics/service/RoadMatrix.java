package com.leeyne.logistics.service;

import java.util.List;

record RoadMatrix(
        String source,
        long warehouseId,
        List<Long> taskIds,
        long[][] distanceMeters,
        long[][] travelSeconds
) {}
