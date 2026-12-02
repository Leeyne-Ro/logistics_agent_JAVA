package com.leeyne.logistics.service;

import com.leeyne.logistics.entity.DispatchBatch;
import com.leeyne.logistics.entity.Route;
import com.leeyne.logistics.entity.RouteStop;
import com.leeyne.logistics.entity.Task;
import com.leeyne.logistics.mapper.DispatchSimulationMapper;
import com.leeyne.logistics.mapper.OperationLogMapper;
import com.leeyne.logistics.mapper.WarehouseMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DispatchSimulationService {
    private final DispatchSimulationMapper simulation;
    private final WarehouseMapper warehouses;
    private final OperationLogMapper logs;
    private final ObjectMapper json;

    public DispatchSimulationService(DispatchSimulationMapper simulation, WarehouseMapper warehouses, OperationLogMapper logs, ObjectMapper json) {
        this.simulation = simulation;
        this.warehouses = warehouses;
        this.logs = logs;
        this.json = json;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void advanceBatch(long batchId, LocalDateTime now) {
        DispatchBatch selectedBatch = simulation.findBatch(batchId);
        if (selectedBatch == null) return;

        if (warehouses.getWarehouseByIdForUpdate(selectedBatch.getWarehouseId()) == null) {
            throw new IllegalStateException("Simulation warehouse missing for batch " + batchId);
        }

        DispatchBatch batch = simulation.lockBatch(batchId);
        if (batch == null || "completed".equals(batch.getStatus())) return;

        if (!selectedBatch.getWarehouseId().equals(batch.getWarehouseId())) {
            throw new IllegalStateException("Simulation warehouse changed for batch " + batchId);
        }

        var tasks = simulation.lockTasks(batchId);
        List<Route> routes = simulation.lockRoutes(batchId);
        List<RouteStop> stops = simulation.lockStops(batchId);

        if (routes.size() != batch.getRouteCount()
                || stops.size() != batch.getTaskCount()
                || tasks.size() != batch.getTaskCount()) {
            throw new IllegalStateException("Incomplete simulation batch " + batchId);
        }

        var tasksById = tasks.stream().collect(Collectors.toMap(Task::getId, Function.identity()));
        var seenTaskIds = new HashSet<Long>();

        for (RouteStop stop : stops) {
            var task = tasksById.get(stop.getTaskId());
            if (task == null || !seenTaskIds.add(task.getId())
                    || !stop.getRouteId().equals(task.getRouteId())
                    || !batch.getWarehouseId().equals(task.getWarehouseId())) {
                throw new IllegalStateException("Invalid simulation task binding for batch " + batchId);
            }
        }

        for (Route route : routes) {
            if (!batch.getWarehouseId().equals(route.getWarehouseId())) {
                throw new IllegalStateException("Route warehouse differs from batch " + batchId);
            }

            List<RouteStop> routeStops = stops.stream().filter(stop -> route.getId().equals(stop.getRouteId())).toList();

            if (routeStops.isEmpty()) {
                throw new IllegalStateException("Simulation route has no stops");
            }
            advanceRoute(batch, route, routeStops, now);
        }

        if (routes.stream().allMatch(route -> "completed".equals(route.getStatus()))
                && "delivering".equals(batch.getStatus())) {
            LocalDateTime completedAt = routes.stream().map(Route::getPlannedReturnAt)
                    .max(LocalDateTime::compareTo).orElseThrow();
            changeBatchStatus(batch, "completed", "complete", completedAt);
        }
    }

    private void advanceRoute(DispatchBatch batch, Route route, List<RouteStop> stops, LocalDateTime now) {
        if ("assigned".equals(route.getStatus()) && !route.getPlannedDepartureAt().isAfter(now)) {
            requireRows(simulation.departTasks(route), stops.size());
            requireRows(simulation.departRoute(route.getId()), 1);
            route.setStatus("delivering");

            event(batch, "route", route.getId(), "depart", route.getPlannedDepartureAt(), null);

            if ("pending_departure".equals(batch.getStatus())) {
                changeBatchStatus(batch, "delivering", "depart", batch.getPlannedDepartureAt());
            }
        }

        if (!"delivering".equals(route.getStatus())) return;

        for (RouteStop stop : stops) {
            if ("pending".equals(stop.getStatus()) && !stop.getDepartureAt().isAfter(now)) {
                requireRows(simulation.completeTask(route, stop.getTaskId()), 1);
                requireRows(simulation.completeStop(stop.getId()), 1);
                stop.setStatus("completed");
                event(
                        batch,
                        "stop",
                        stop.getId(),
                        "complete",
                        stop.getDepartureAt(),
                        stop.getTaskId());
            }
        }

        if (!route.getPlannedReturnAt().isAfter(now)
                && stops.stream().allMatch(stop -> "completed".equals(stop.getStatus()))
                && simulation.countUnfinishedTasks(route.getId()) == 0) {
            requireRows(simulation.returnRoute(route.getId()), 1);
            route.setStatus("completed");
            event(
                    batch,
                    "route",
                    route.getId(),
                    "return",
                    route.getPlannedReturnAt(),
                    null);
        }
    }

    private void changeBatchStatus(DispatchBatch batch, String nextStatus, String event, LocalDateTime effectiveAt) {
        requireRows(simulation.changeBatchStatus(
                batch.getId(),
                batch.getStatus(),
                nextStatus
        ), 1);

        batch.setStatus(nextStatus);
        event(
                batch,
                "batch",
                batch.getId(),
                event,
                effectiveAt,
                null);
    }

    private void event(
            DispatchBatch batch,
            String type,
            long id,
            String event,
            LocalDateTime effectiveAt,
            Long taskId
    ) {
        var eventDetails = json.createObjectNode();

        eventDetails.put("mode", "scheduled_simulation");
        eventDetails.put("batchId", batch.getId());
        eventDetails.put("effectiveAt", effectiveAt.atOffset(ZoneOffset.UTC).toString());

        if (taskId != null) {
            eventDetails.put("taskId", taskId);
        }

        String entityType = switch (type) {
            case "batch" -> "dispatch_batch";
            case "stop" -> "route_stop";
            default -> "route";
        };

        requireRows(logs.insertSimulationEvent(
                batch.getWarehouseId(),
                "simulation_" + type + "_" + event,
                entityType,
                id,
                type + ":" + id + ":" + event,
                json.writeValueAsString(eventDetails)
        ), 1);
    }

    private void requireRows(int actual, int expected) {
        if (actual != expected) {
            throw new IllegalStateException("Simulation state or task binding is inconsistent");
        }
    }
}
