package com.leeyne.logistics.service;

import com.google.ortools.Loader;
import com.google.ortools.constraintsolver.*;
import com.leeyne.logistics.service.PlanningJobService.CapacitySnapshot;
import com.leeyne.logistics.service.PlanningJobService.PlanningInputSnapshot;
import com.leeyne.logistics.service.PlanningJobService.TaskSnapshot;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.*;

final class FixedMatrixPlanningSolver {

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
    record Solution(RoadMatrix matrix, Result result) {}

    Result solve(PlanningInputSnapshot input, RoadMatrix matrix) {
        Map<Long, Integer> nodeIndexByTaskId = new HashMap<>();
        for (int i = 0; i < matrix.taskIds().size(); i++) {
            nodeIndexByTaskId.put(matrix.taskIds().get(i), i + 1);
        }

        List<TaskSnapshot>  remaining = new ArrayList<>(input.tasks());
        List<Route> routes = new ArrayList<>();

        for (CapacitySnapshot capacity : input.capacity()) {
            Route route = buildRoute(
                    input.departureAt(),
                    capacity,
                    remaining.iterator(),
                    matrix,
                    nodeIndexByTaskId
            );
            if (route != null) routes.add(route);
        }

        List<Long> unassignedTaskIds = remaining.stream().map(TaskSnapshot::id).toList();   // 未安排的任务列表

        Result result = new Result(
                matrix.source(),
                List.copyOf(routes),
                unassignedTaskIds
        );

        return result;
    }

    Result solveWithOrTools(PlanningInputSnapshot input, RoadMatrix matrix) {
        Loader.loadNativeLibraries();

        RoutingIndexManager manager = new RoutingIndexManager(
                matrix.distanceMeters().length,
                input.capacity().size(),
                0
        );
        RoutingModel routing = createRoutingModel(manager, input, matrix);
        Assignment assignment = searchRoutes(routing);

        if (assignment == null) {
            throw new IllegalStateException("OR-Tools returned no assignment");
        }

        List<Route> routes = new ArrayList<>();
        Set<Long> assignedTaskIds = new HashSet<>();

        for (int vehicle = 0; vehicle < input.capacity().size(); vehicle++) {
            if (!routing.isVehicleUsed(assignment, vehicle)) continue;

            List<Stop> stops = new ArrayList<>();
            OffsetDateTime availableAt = input.departureAt();
            long distanceMeters = 0;
            int fromNode = 0;
            long index = routing.start(vehicle);

            while (true) {
                index = assignment.value(routing.nextVar(index));
                if (routing.isEnd(index)) break;

                int toNode = manager.indexToNode(index);
                TaskSnapshot task = input.tasks().get(toNode - 1);

                OffsetDateTime arrival = availableAt.plusSeconds(matrix.travelSeconds()[fromNode][toNode]);
                OffsetDateTime start = arrival.isBefore(task.receiveStartAt()) ? task.receiveStartAt() : arrival;
                OffsetDateTime finish = start.plusSeconds(task.serviceDurationSeconds());

                stops.add(new Stop(task.id(), arrival, start, finish));
                assignedTaskIds.add(task.id());
                distanceMeters += matrix.distanceMeters()[fromNode][toNode];
                availableAt = finish;
                fromNode = toNode;
            }

            CapacitySnapshot capacity = input.capacity().get(vehicle);
            routes.add(new Route(
                    capacity.vehicleId(),
                    capacity.driverId(),
                    List.copyOf(stops),
                    availableAt.plusSeconds(matrix.travelSeconds()[fromNode][0]),
                    distanceMeters + matrix.distanceMeters()[fromNode][0]
            ));
        }

        List<Long> unassignedTaskIds = matrix.taskIds().stream()
                .filter(taskId -> !assignedTaskIds.contains(taskId))
                .toList();

        return new Result(matrix.source(), List.copyOf(routes), unassignedTaskIds);
    }

    private RoutingModel createRoutingModel(RoutingIndexManager manager, PlanningInputSnapshot input, RoadMatrix matrix) {
        RoutingModel routing = new RoutingModel(manager);

        int distanceCallback = routing.registerTransitCallback(
                (fromIndex, toIndex) -> {
                    int fromNode = manager.indexToNode(fromIndex);
                    int toNode = manager.indexToNode(toIndex);
                    return matrix.distanceMeters()[fromNode][toNode];
                }
        );

        routing.setArcCostEvaluatorOfAllVehicles(distanceCallback);
        addCapacityConstraints(routing, manager, input);
        addTimeDimension(routing, manager, input, matrix);
        addUnassignedTaskPenalty(routing, manager, input, matrix);

        return routing;
    }

    private Assignment searchRoutes(RoutingModel routing) {
        RoutingSearchParameters parameters = main.defaultRoutingSearchParameters()
                .toBuilder()
                .setFirstSolutionStrategy(FirstSolutionStrategy.Value.PARALLEL_CHEAPEST_INSERTION)
                .setLocalSearchMetaheuristic(LocalSearchMetaheuristic.Value.GUIDED_LOCAL_SEARCH)
                .setTimeLimit(com.google.protobuf.Duration.newBuilder().setSeconds(5).build())
                .build();

        return routing.solveWithParameters(parameters);
    }

    private void addCapacityConstraints(RoutingModel routing, RoutingIndexManager manager, PlanningInputSnapshot input) {
        long[] weightByNode = new long[input.tasks().size() + 1];
        long[] volumeByNode = new long[input.tasks().size() + 1];

        for (int i = 0; i < input.tasks().size(); i++) {
            TaskSnapshot task = input.tasks().get(i);
            weightByNode[i + 1] = task.weightKg().movePointRight(3).longValueExact();
            volumeByNode[i + 1] = task.volumeM3().movePointRight(6).longValueExact();
        }

        long[] weightCapacityByVehicle = new long[input.capacity().size()];
        long[] volumeCapacityByVehicle = new long[input.capacity().size()];

        for (int i = 0; i < input.capacity().size(); i++) {
            CapacitySnapshot vehicle = input.capacity().get(i);

            weightCapacityByVehicle[i] = vehicle.capacityWeightKg().movePointRight(3).longValueExact();
            volumeCapacityByVehicle[i] = vehicle.capacityVolumeM3().movePointRight(6).longValueExact();
        }

        int weightCallback = routing.registerUnaryTransitCallback(
                index -> weightByNode[manager.indexToNode(index)]
        );
        int volumeCallback = routing.registerUnaryTransitCallback(
                index -> volumeByNode[manager.indexToNode(index)]
        );

        routing.addDimensionWithVehicleCapacity(
                weightCallback,
                0,
                weightCapacityByVehicle,
                true,
                "Weight"
        );
        routing.addDimensionWithVehicleCapacity(
                volumeCallback,
                0,
                volumeCapacityByVehicle,
                true,
                "Volume"
        );
    }

    private void addTimeDimension(
            RoutingModel routing,
            RoutingIndexManager manager,
            PlanningInputSnapshot input,
            RoadMatrix matrix
    ) {
        long[] latestReturnByVehicle = new long[input.capacity().size()];
        long horizon = 0;

        for (int i = 0; i < input.capacity().size(); i++) {
            long latestReturn = Duration.between(
                    input.departureAt(),
                    input.capacity().get(i).latestReturnAt()
            ).getSeconds();

            latestReturnByVehicle[i] = latestReturn;
            horizon = Math.max(horizon, latestReturn);
        }

        int timeCallback = routing.registerTransitCallback(
                (fromIndex, toIndex) -> {
                    int fromNode = manager.indexToNode(fromIndex);
                    int toNode = manager.indexToNode(toIndex);

                    long serviceSeconds = fromNode == 0 ? 0 : input.tasks().get(fromNode - 1).serviceDurationSeconds();

                    return serviceSeconds + matrix.travelSeconds()[fromNode][toNode];
                }
        );

        routing.addDimension(timeCallback, horizon, horizon, true, "Time");
        RoutingDimension timeDimension = routing.getMutableDimension("Time");

        for (int i = 0; i < latestReturnByVehicle.length; i++) {
            timeDimension.cumulVar(routing.end(i)).setMax(latestReturnByVehicle[i]);
        }

        for (int i = 0; i < input.tasks().size(); i++) {
            TaskSnapshot task = input.tasks().get(i);
            long index = manager.nodeToIndex(i + 1);

            Duration untilOpen = Duration.between(input.departureAt(), task.receiveStartAt());
            long earliestStart = Math.max(
                    0,
                    untilOpen.getSeconds() + (untilOpen.getNano() == 0 ? 0 : 1)
            );

            long latestStart = Duration.between(input.departureAt(), task.receiveEndAt()).getSeconds() - task.serviceDurationSeconds();
            latestStart = Math.min(latestStart, horizon);

            if (latestStart < earliestStart) {
                routing.addDisjunction(new long[]{index}, 0);
                routing.activeVar(index).setValue(0);
                continue;
            }

            timeDimension.cumulVar(index).setRange(earliestStart, latestStart);
        }
    }

    // 未安排任务的惩罚
    private void addUnassignedTaskPenalty(
            RoutingModel routing,
            RoutingIndexManager manager,
            PlanningInputSnapshot input,
            RoadMatrix matrix
    ) {
        long maxLegDistance = 0;
        for (long[] row : matrix.distanceMeters()) {
            for (long distance : row) {
                maxLegDistance = Math.max(maxLegDistance, distance);
            }
        }

        long maxLegCount = (long) input.tasks().size() + input.capacity().size();
        long maxTotalDistance = Math.multiplyExact(maxLegCount, maxLegDistance);
        long penalty = Math.addExact(maxTotalDistance, 1);

        for (int node = 1; node <= input.tasks().size(); node++) {
            long index = manager.nodeToIndex(node);
            if (routing.activeVar(index).max() == 0) continue;

            routing.addDisjunction(new long[]{index}, penalty);
        }
    }

    private Route buildRoute(
            OffsetDateTime departure,
            CapacitySnapshot capacity,
            Iterator<TaskSnapshot> remaining,
            RoadMatrix matrix,
            Map<Long, Integer> nodeIndexByTaskId
    ) {
        var stops = new ArrayList<Stop>();
        var availableAt = departure;
        var weight = BigDecimal.ZERO;
        var volume = BigDecimal.ZERO;

        // 上一站
        int fromNode = 0;
        long distanceMeters = 0;

        // 排路线
        while (remaining.hasNext()) {
            TaskSnapshot task = remaining.next();

            BigDecimal nextWeight = weight.add(task.weightKg());
            BigDecimal nextVolume = volume.add(task.volumeM3());

            if (nextWeight.compareTo(capacity.capacityWeightKg()) > 0
                    || nextVolume.compareTo(capacity.capacityVolumeM3()) > 0
            ) continue;

            int toNode = nodeIndexByTaskId.get(task.id());

            // availableAt是从上一个地点出发时间；
            // availableAt + 路程时间 = 达到门店的时间；若到门店时，早于门店服务开始时间，则等待，否则直接开始服务
            // start + 服务时长 = 离开此门店的时间
            var arrival = availableAt.plusSeconds(matrix.travelSeconds()[fromNode][toNode]);
            var start = arrival.isBefore(task.receiveStartAt()) ? task.receiveStartAt() : arrival;
            var finish = start.plusSeconds(task.serviceDurationSeconds());
            var returnAt = finish.plusSeconds(matrix.travelSeconds()[toNode][0]);

            // 收货窗口结束前，必须完成卸货并离开 && 要在最晚返仓时间前回到仓库。
            if (finish.isAfter(task.receiveEndAt()) || returnAt.isAfter(capacity.latestReturnAt())) {
                continue;
            }

            stops.add(new Stop(task.id(), arrival, start, finish));
            distanceMeters += matrix.distanceMeters()[fromNode][toNode];
            fromNode = toNode;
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
                availableAt.plusSeconds(matrix.travelSeconds()[fromNode][0]),
                distanceMeters + matrix.distanceMeters()[fromNode][0]       // 最后要加上一段返仓
        );
    }
}
