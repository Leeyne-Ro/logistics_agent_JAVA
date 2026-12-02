package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.response.DispatchBatchResponse;
import com.leeyne.logistics.entity.DispatchBatch;
import com.leeyne.logistics.entity.Route;
import com.leeyne.logistics.entity.RouteStop;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.DispatchBatchMapper;
import com.leeyne.logistics.mapper.RouteMapper;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.security.LoginUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class DispatchBatchService {

    private final DispatchBatchMapper dispatchBatchMapper;
    private final CurrentAccount currentAccount;
    private final RouteMapper routeMapper;
    private final ObjectMapper objectMapper;

    public DispatchBatchService(DispatchBatchMapper dispatchBatchMapper, CurrentAccount currentAccount, RouteMapper routeMapper, ObjectMapper objectMapper) {
        this.dispatchBatchMapper = dispatchBatchMapper;
        this.currentAccount = currentAccount;
        this.routeMapper = routeMapper;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public PageResponse<DispatchBatchResponse> getBatchPage(
            Long warehouseId,
            LocalDate businessDate,
            String status,
            int page,
            int size
    ) {
        if (page < 1) {
            throw new BusinessException(ErrorCode.PAGE_NUMBER_INVALID);
        }
        if (size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.PAGE_SIZE_INVALID);
        }
        if (warehouseId != null && warehouseId <= 0) {
            throw new BusinessException(ErrorCode.WAREHOUSE_ID_INVALID);
        }

        LoginUser loginUser = currentAccount.getLoginUser();

        Long queryWarehouseId;
        if ("system_admin".equals(loginUser.getRole())) {
            queryWarehouseId = warehouseId;
        } else {
            queryWarehouseId = TaskService.resolveTaskWarehouseId(loginUser, warehouseId);
        }

        String queryStatus = status == null || status.isBlank() ? null : status.strip();
        if (queryStatus != null
                && !List.of("pending_departure", "delivering", "completed").contains(queryStatus)) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT);
        }

        long offset = (page - 1L) * size;
        long totalBatches = dispatchBatchMapper.countByCondition(queryWarehouseId, businessDate, queryStatus);

        List<DispatchBatchResponse> batchRecords = dispatchBatchMapper
                .selectPage(queryWarehouseId, businessDate, queryStatus, offset, size)
                .stream()
                .map(DispatchBatchResponse::from)
                .toList();

        return new PageResponse<>(batchRecords, totalBatches, page, size, Math.ceilDiv(totalBatches, size));
    }

    @Transactional(readOnly = true)
    public JsonNode getBatchDetail(long batchId) {
        DispatchBatch batch = requireAccessibleBatch(batchId);

        List<Route> routes = routeMapper.findByBatchId(batchId);
        List<RouteStop> stops = routeMapper.findStopsByBatchId(batchId);

        Map<Long, List<RouteStop>> stopsByRouteId = new HashMap<>();
        for (RouteStop stop : stops) {
            stopsByRouteId.computeIfAbsent(stop.getRouteId(), routeId -> new ArrayList<>()).add(stop);
        }

        ObjectNode batchDetail = objectMapper.valueToTree(DispatchBatchResponse.from(batch));
        batchDetail.set("warehouseSnapshot", objectMapper.readTree(batch.getWarehouseSnapshot()));

        var routeDetails = batchDetail.putArray("routes");

        // 逐条拼接车辆路线
        for (Route route : routes) {
            ObjectNode routeDetail = routeDetails.addObject();
            routeDetail.put("id", route.getId());
            routeDetail.put("vehicleId", route.getVehicleId());
            routeDetail.put("driverId", route.getDriverId());
            routeDetail.put("status", route.getStatus());
            routeDetail.put(
                    "plannedReturnAt",
                    route.getPlannedReturnAt().atOffset(ZoneOffset.UTC).toString()
            );
            routeDetail.put("distanceM", route.getDistanceM());
            routeDetail.put("totalWeightKg", route.getTotalWeightKg());
            routeDetail.put("totalVolumeM3", route.getTotalVolumeM3());
            routeDetail.set("resourceSnapshot", objectMapper.readTree(route.getResourceSnapshot()));

            var stopDetails = routeDetail.putArray("stops");

            for (RouteStop stop : stopsByRouteId.getOrDefault(route.getId(), List.of())) {
                ObjectNode stopDetail = stopDetails.addObject();
                stopDetail.put("taskId", stop.getTaskId());
                stopDetail.put("sequenceNo", stop.getSequenceNo());
                stopDetail.set("taskSnapshot", objectMapper.readTree(stop.getTaskSnapshot()));
                stopDetail.put(
                        "arrivalAt",
                        stop.getArrivalAt().atOffset(ZoneOffset.UTC).toString()
                );
                stopDetail.put(
                        "serviceStartAt",
                        stop.getServiceStartAt().atOffset(ZoneOffset.UTC).toString()
                );
                stopDetail.put(
                        "departureAt",
                        stop.getDepartureAt().atOffset(ZoneOffset.UTC).toString()
                );
            }
        }
        return batchDetail;
    }

    @Transactional(readOnly = true)
    public JsonNode getBatchMapData(long batchId) {
        requireAccessibleBatch(batchId);

        List<Route> routes = routeMapper.findByBatchId(batchId);

        ObjectNode mapData = objectMapper.createObjectNode();
        mapData.put("batchId", batchId);
        mapData.put("source", "unknown");
        var mapRoutes = mapData.putArray("routes");

        for (Route route : routes) {
            JsonNode routeMapSnapshot = objectMapper.readTree(route.getMapSnapshot());

            if (mapRoutes.isEmpty()) {
                mapData.put("source", routeMapSnapshot.path("source").asText());
            }

            mapRoutes.add(routeMapSnapshot);
        }
        return mapData;
    }

    private DispatchBatch requireAccessibleBatch(long batchId) {
        if (batchId <= 0) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT);
        }

        DispatchBatch batch = dispatchBatchMapper.findById(batchId);
        if (batch == null) {
            throw new BusinessException(ErrorCode.DISPATCH_BATCH_NOT_FOUND);
        }

        TaskService.resolveTaskWarehouseId(currentAccount.getLoginUser(), batch.getWarehouseId());

        return batch;
    }


}