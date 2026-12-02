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
        for (int taskIndex = 0; taskIndex < matrix.taskIds().size(); taskIndex++) {
            nodeIndexByTaskId.put(matrix.taskIds().get(taskIndex), taskIndex + 1);
        }

        List<TaskSnapshot>  remainingTasks = new ArrayList<>(input.tasks());
        List<Route> routes = new ArrayList<>();

        for (CapacitySnapshot capacity : input.capacity()) {
            Route route = buildRoute(
                    input.departureAt(),
                    capacity,
                    remainingTasks.iterator(),
                    matrix,
                    nodeIndexByTaskId
            );
            if (route != null) routes.add(route);
        }

        List<Long> unassignedTaskIds = remainingTasks.stream().map(TaskSnapshot::id).toList();   // 未安排的任务列表

        Result planningResult = new Result(
                matrix.source(),
                List.copyOf(routes),
                unassignedTaskIds
        );

        return planningResult;
    }

    Result solveWithOrTools(PlanningInputSnapshot input, RoadMatrix matrix) {
        Loader.loadNativeLibraries();

        RoutingIndexManager indexManager = new RoutingIndexManager(
                matrix.distanceMeters().length,
                input.capacity().size(),
                0
        );
        RoutingModel routingModel = createRoutingModel(indexManager, input, matrix);
        Assignment assignment = searchRoutes(routingModel);

        if (assignment == null) {
            throw new IllegalStateException("OR-Tools returned no assignment");
        }

        List<Route> routes = new ArrayList<>();
        Set<Long> assignedTaskIds = new HashSet<>();

        for (int vehicleIndex = 0; vehicleIndex < input.capacity().size(); vehicleIndex++) {
            if (!routingModel.isVehicleUsed(assignment, vehicleIndex)) continue;

            List<Stop> stops = new ArrayList<>();
            OffsetDateTime availableAt = input.departureAt();
            long distanceMeters = 0;
            int fromNode = 0;
            long routingIndex = routingModel.start(vehicleIndex);

            while (true) {
                routingIndex = assignment.value(routingModel.nextVar(routingIndex));
                if (routingModel.isEnd(routingIndex)) break;

                int toNode = indexManager.indexToNode(routingIndex);
                TaskSnapshot task = input.tasks().get(toNode - 1);

                OffsetDateTime arrivalAt = availableAt.plusSeconds(matrix.travelSeconds()[fromNode][toNode]);
                OffsetDateTime serviceStartAt = arrivalAt.isBefore(task.receiveStartAt()) ? task.receiveStartAt() : arrivalAt;
                OffsetDateTime departureAt = serviceStartAt.plusSeconds(task.serviceDurationSeconds());

                stops.add(new Stop(task.id(), arrivalAt, serviceStartAt, departureAt));
                assignedTaskIds.add(task.id());
                distanceMeters += matrix.distanceMeters()[fromNode][toNode];
                availableAt = departureAt;
                fromNode = toNode;
            }

            CapacitySnapshot capacity = input.capacity().get(vehicleIndex);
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

    private RoutingModel createRoutingModel(RoutingIndexManager indexManager, PlanningInputSnapshot input, RoadMatrix matrix) {
        RoutingModel routingModel = new RoutingModel(indexManager);

        int distanceCallbackId = routingModel.registerTransitCallback(
                (fromIndex, toIndex) -> {
                    int fromNode = indexManager.indexToNode(fromIndex);
                    int toNode = indexManager.indexToNode(toIndex);
                    return matrix.distanceMeters()[fromNode][toNode];
                }
        );

        routingModel.setArcCostEvaluatorOfAllVehicles(distanceCallbackId);
        addCapacityConstraints(routingModel, indexManager, input);
        addTimeDimension(routingModel, indexManager, input, matrix);
        addUnassignedTaskPenalty(routingModel, indexManager, input, matrix);

        return routingModel;
    }

    private Assignment searchRoutes(RoutingModel routing) {
        RoutingSearchParameters searchParameters = main.defaultRoutingSearchParameters()
                .toBuilder()
                .setFirstSolutionStrategy(FirstSolutionStrategy.Value.PARALLEL_CHEAPEST_INSERTION)
                .setLocalSearchMetaheuristic(LocalSearchMetaheuristic.Value.GUIDED_LOCAL_SEARCH)
                .setTimeLimit(com.google.protobuf.Duration.newBuilder().setSeconds(5).build())
                .build();

        return routing.solveWithParameters(searchParameters);
    }

    private void addCapacityConstraints(RoutingModel routing, RoutingIndexManager manager, PlanningInputSnapshot input) {
        long[] weightByNode = new long[input.tasks().size() + 1];
        long[] volumeByNode = new long[input.tasks().size() + 1];

        for (int taskIndex = 0; taskIndex < input.tasks().size(); taskIndex++) {
            TaskSnapshot task = input.tasks().get(taskIndex);
            weightByNode[taskIndex + 1] = task.weightKg().movePointRight(3).longValueExact();
            volumeByNode[taskIndex + 1] = task.volumeM3().movePointRight(6).longValueExact();
        }

        long[] weightCapacityByVehicle = new long[input.capacity().size()];
        long[] volumeCapacityByVehicle = new long[input.capacity().size()];

        for (int vehicleIndex = 0; vehicleIndex < input.capacity().size(); vehicleIndex++) {
            CapacitySnapshot vehicle = input.capacity().get(vehicleIndex);

            weightCapacityByVehicle[vehicleIndex] = vehicle.capacityWeightKg().movePointRight(3).longValueExact();
            volumeCapacityByVehicle[vehicleIndex] = vehicle.capacityVolumeM3().movePointRight(6).longValueExact();
        }

        int weightCallbackId = routing.registerUnaryTransitCallback(
                index -> weightByNode[manager.indexToNode(index)]
        );
        int volumeCallbackId = routing.registerUnaryTransitCallback(
                index -> volumeByNode[manager.indexToNode(index)]
        );

        routing.addDimensionWithVehicleCapacity(
                weightCallbackId,
                0,
                weightCapacityByVehicle,
                true,
                "Weight"
        );
        routing.addDimensionWithVehicleCapacity(
                volumeCallbackId,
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
        long planningHorizonSeconds = 0;

        for (int vehicleIndex = 0; vehicleIndex < input.capacity().size(); vehicleIndex++) {
            long latestReturnSeconds = Duration.between(
                    input.departureAt(),
                    input.capacity().get(vehicleIndex).latestReturnAt()
            ).getSeconds();

            latestReturnByVehicle[vehicleIndex] = latestReturnSeconds;
            planningHorizonSeconds = Math.max(planningHorizonSeconds, latestReturnSeconds);
        }

        int timeCallbackId = routing.registerTransitCallback(
                (fromIndex, toIndex) -> {
                    int fromNode = manager.indexToNode(fromIndex);
                    int toNode = manager.indexToNode(toIndex);

                    long serviceSeconds = fromNode == 0 ? 0 : input.tasks().get(fromNode - 1).serviceDurationSeconds();

                    return serviceSeconds + matrix.travelSeconds()[fromNode][toNode];
                }
        );

        routing.addDimension(timeCallbackId, planningHorizonSeconds, planningHorizonSeconds, true, "Time");
        RoutingDimension timeDimension = routing.getMutableDimension("Time");

        for (int vehicleIndex = 0; vehicleIndex < latestReturnByVehicle.length; vehicleIndex++) {
            timeDimension.cumulVar(routing.end(vehicleIndex)).setMax(latestReturnByVehicle[vehicleIndex]);
        }

        for (int taskIndex = 0; taskIndex < input.tasks().size(); taskIndex++) {
            TaskSnapshot task = input.tasks().get(taskIndex);
            long taskRoutingIndex = manager.nodeToIndex(taskIndex + 1);

            Duration timeUntilReceiveWindow = Duration.between(input.departureAt(), task.receiveStartAt());
            long earliestStartSeconds = Math.max(
                    0,
                    timeUntilReceiveWindow.getSeconds() + (timeUntilReceiveWindow.getNano() == 0 ? 0 : 1)
            );

            long latestStartSeconds = Duration.between(input.departureAt(), task.receiveEndAt()).getSeconds() - task.serviceDurationSeconds();
            latestStartSeconds = Math.min(latestStartSeconds, planningHorizonSeconds);

            if (latestStartSeconds < earliestStartSeconds) {
                routing.addDisjunction(new long[]{taskRoutingIndex}, 0);
                routing.activeVar(taskRoutingIndex).setValue(0);
                continue;
            }

            timeDimension.cumulVar(taskRoutingIndex).setRange(earliestStartSeconds, latestStartSeconds);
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
        for (long[] distancesFromNode : matrix.distanceMeters()) {
            for (long distance : distancesFromNode) {
                maxLegDistance = Math.max(maxLegDistance, distance);
            }
        }

        long maxLegCount = (long) input.tasks().size() + input.capacity().size();
        long maxTotalDistance = Math.multiplyExact(maxLegCount, maxLegDistance);
        long unassignedPenalty = Math.addExact(maxTotalDistance, 1);

        for (int node = 1; node <= input.tasks().size(); node++) {
            long taskRoutingIndex = manager.nodeToIndex(node);
            if (routing.activeVar(taskRoutingIndex).max() == 0) continue;

            routing.addDisjunction(new long[]{taskRoutingIndex}, unassignedPenalty);
        }
    }

    private Route buildRoute(
            OffsetDateTime departure,
            CapacitySnapshot capacity,
            Iterator<TaskSnapshot> remainingTasks,
            RoadMatrix matrix,
            Map<Long, Integer> nodeIndexByTaskId
    ) {
        var stops = new ArrayList<Stop>();
        var availableAt = departure;
        var loadedWeightKg = BigDecimal.ZERO;
        var loadedVolumeM3 = BigDecimal.ZERO;

        // 上一站
        int fromNode = 0;
        long distanceMeters = 0;

        // 排路线
        while (remainingTasks.hasNext()) {
            TaskSnapshot task = remainingTasks.next();

            BigDecimal nextWeightKg = loadedWeightKg.add(task.weightKg());
            BigDecimal nextVolumeM3 = loadedVolumeM3.add(task.volumeM3());

            if (nextWeightKg.compareTo(capacity.capacityWeightKg()) > 0
                    || nextVolumeM3.compareTo(capacity.capacityVolumeM3()) > 0
            ) continue;

            int toNode = nodeIndexByTaskId.get(task.id());

            // availableAt是从上一个地点出发时间；
            // availableAt + 路程时间 = 达到门店的时间；若到门店时，早于门店服务开始时间，则等待，否则直接开始服务
            // start + 服务时长 = 离开此门店的时间
            var arrivalAt = availableAt.plusSeconds(matrix.travelSeconds()[fromNode][toNode]);
            var serviceStartAt = arrivalAt.isBefore(task.receiveStartAt()) ? task.receiveStartAt() : arrivalAt;
            var departureAt = serviceStartAt.plusSeconds(task.serviceDurationSeconds());
            var returnAt = departureAt.plusSeconds(matrix.travelSeconds()[toNode][0]);

            // 收货窗口结束前，必须完成卸货并离开 && 要在最晚返仓时间前回到仓库。
            if (departureAt.isAfter(task.receiveEndAt()) || returnAt.isAfter(capacity.latestReturnAt())) {
                continue;
            }

            stops.add(new Stop(task.id(), arrivalAt, serviceStartAt, departureAt));
            distanceMeters += matrix.distanceMeters()[fromNode][toNode];
            fromNode = toNode;
            availableAt = departureAt;
            loadedWeightKg = nextWeightKg;
            loadedVolumeM3 = nextVolumeM3;
            remainingTasks.remove();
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
