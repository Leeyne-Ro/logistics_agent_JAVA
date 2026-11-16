package com.leeyne.logistics.service;

import com.leeyne.logistics.service.PlanningJobService.CapacitySnapshot;
import com.leeyne.logistics.service.PlanningJobService.PlanningInputSnapshot;
import com.leeyne.logistics.service.PlanningJobService.TaskSnapshot;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

final class FixedMatrixPlanningSolver {
    private static final int DISTANCE_METERS = 1_000;   // 模拟路程
    private static final int TRAVEL_SECONDS = 600;      // 模拟路程时间

    record Matrix(
            String source,
            int distanceMetersBetweenDistinctNodes,
            int travelSecondsBetweenDistinctNodes,
            long warehouseId, List<Long> taskIds
    ) {}
    record Stop(
            long taskId,
            OffsetDateTime arrivalAt,
            OffsetDateTime serviceStartAt,
            OffsetDateTime departureAt
    ) {}
    record Route(
            long vehicleId,
            long driverId, List<Stop> stops,
            OffsetDateTime returnAt,
            long distanceMeters
    ) {}
    record Result(String source, List<Route> routes, List<Long> unassignedTaskIds) {}
    record Solution(Matrix matrix, Result result) {}

    Solution solve(PlanningInputSnapshot input) {
        List<TaskSnapshot>  remaining = new ArrayList<>(input.tasks());
        List<Route> routes = new ArrayList<>();

        for (CapacitySnapshot capacity : input.capacity()) {
            Route route = buildRoute(input.departureAt(), capacity, remaining.iterator());
            if (route != null) routes.add(route);
        }

        List<Long> allTaskIds = input.tasks().stream().map(TaskSnapshot::id).toList();
        List<Long> unassignedTaskIds = remaining.stream().map(TaskSnapshot::id).toList();   // 未安排的任务列表

        Matrix matrix = new Matrix(
                "fixed_test",
                DISTANCE_METERS,
                TRAVEL_SECONDS,
                input.warehouse().id(),
                allTaskIds
        );

        Result result = new Result(
                matrix.source(),
                List.copyOf(routes),
                unassignedTaskIds
        );

        return new Solution(matrix, result);
    }

    private Route buildRoute(
            OffsetDateTime departure,
            CapacitySnapshot capacity,
            Iterator<TaskSnapshot> remaining
    ) {
        var stops = new ArrayList<Stop>();
        var availableAt = departure;
        var weight = BigDecimal.ZERO;
        var volume = BigDecimal.ZERO;

        // 排路线
        while (remaining.hasNext()) {
            TaskSnapshot task = remaining.next();

            BigDecimal nextWeight = weight.add(task.weightKg());
            BigDecimal nextVolume = volume.add(task.volumeM3());

            if (nextWeight.compareTo(capacity.capacityWeightKg()) > 0
                    || nextVolume.compareTo(capacity.capacityVolumeM3()) > 0
            ) continue;

            // availableAt是从上一个地点出发时间；
            // availableAt + 路程时间 = 达到门店的时间；若到门店时，早于门店服务开始时间，则等待，否则直接开始服务
            // start + 服务时长 = 离开此门店的时间
            var arrival = availableAt.plusSeconds(TRAVEL_SECONDS);
            var start = arrival.isBefore(task.receiveStartAt()) ? task.receiveStartAt() : arrival;
            var finish = start.plusSeconds(task.serviceDurationSeconds());

            // 收货窗口结束前，必须完成卸货并离开 && 要在最晚返仓时间前回到仓库。
            if (finish.isAfter(task.receiveEndAt())
                    || finish.plusSeconds(TRAVEL_SECONDS).isAfter(capacity.latestReturnAt())
            ) continue;

            stops.add(new Stop(task.id(), arrival, start, finish));

            availableAt = finish;
            weight = nextWeight;
            volume = nextVolume;
            remaining.remove();
        }

        if (stops.isEmpty()) return null;

        return new Route(
                capacity.vehicleId(),
                capacity.driverId(),
                List.copyOf(stops),
                availableAt.plusSeconds(TRAVEL_SECONDS),
                (stops.size() + 1L) * DISTANCE_METERS       // 最后要加上一段返仓
        );
    }
}
