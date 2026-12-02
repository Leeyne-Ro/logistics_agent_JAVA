package com.leeyne.logistics.service;


import com.leeyne.logistics.entity.PlanningJob;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.PlanningJobMapper;
import com.leeyne.logistics.service.PlanningJobClaimService.ClaimedJob;
import com.leeyne.logistics.service.PlanningJobService.PlanningInputSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

@Service
public class PlanningJobProcessor {
    @Value("${app.planning.amap.enabled:false}")
    private boolean amapEnabled;

    private static final Logger log = LoggerFactory.getLogger(PlanningJobProcessor.class);
    private static final int DISTANCE_METERS = 1_000;   // 模拟路程
    private static final int TRAVEL_SECONDS = 600;      // 模拟路程时间
    private static final int AMAP_MAX_ORIGINS_PER_REQUEST = 100;

    private final AmapClient amapClient;
    private final PlanningJobMapper planningJobMapper;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transaction;
    private final FixedMatrixPlanningSolver solver = new FixedMatrixPlanningSolver();

    private record RoadLeg(long distanceMeters, long travelSeconds) {}

    public PlanningJobProcessor(AmapClient amapClient, PlanningJobMapper planningJobMapper, ObjectMapper objectMapper, PlatformTransactionManager transactionManager) {
        this.amapClient = amapClient;
        this.planningJobMapper = planningJobMapper;
        this.objectMapper = objectMapper;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public void process(ClaimedJob claim) {
        PlanningJob job = planningJobMapper.findActiveExecution(claim.jobId(), claim.executionToken());
        if (job == null) return;

        String failureReason = "PLANNING_INPUT_READ_FAILED";
        try {
            String inputSnapshot = job.getInputSnapshot();      // JSON格式
            // 转为JAVA对象
            PlanningInputSnapshot planningInput = objectMapper.readValue(inputSnapshot, PlanningInputSnapshot.class);
            if (planningInput == null || planningInput.warehouse() == null || planningInput.departureAt() == null
                    || planningInput.tasks() == null || planningInput.tasks().isEmpty()
                    || planningInput.capacity() == null || planningInput.capacity().isEmpty()) {
                throw new IllegalStateException("Incomplete planning input snapshot");
            }

            failureReason = ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE.name();
            RoadMatrix roadMatrix = amapEnabled ? buildAmapMatrix(planningInput) : build(planningInput);
            failureReason = "PLANNING_SOLVER_FAILED";
            FixedMatrixPlanningSolver.Result planningResult = solver.solveWithOrTools(planningInput, roadMatrix);

            failureReason = "PLANNING_RESULT_SAVE_FAILED";
            String matrixJson = objectMapper.writeValueAsString(roadMatrix);
            String resultJson = objectMapper.writeValueAsString(planningResult);

            // 保存事物
            transaction.executeWithoutResult(status -> {
                if (planningJobMapper.markSucceeded(
                        claim.jobId(),
                        claim.executionToken(),
                        matrixJson
                ) != 1
                ) return;

                if (planningJobMapper.insertResult(claim.jobId(), resultJson) != 1) {
                    throw new IllegalStateException("规划结果写入失败");
                }
            });
        } catch (RuntimeException e) {
            log.error("Planning job {} failed", claim.jobId(), e);

            planningJobMapper.markFailed(
                    claim.jobId(),
                    claim.executionToken(),
                    failureReason,
                    null
            );
        }
    }

    private RoadMatrix build(PlanningInputSnapshot input) {
        List<Long> taskIds = input.tasks().stream()
                .map(PlanningJobService.TaskSnapshot::id)
                .toList();

        int nodeCount = taskIds.size() + 1;
        long[][] distanceMeters = new long[nodeCount][nodeCount];
        long[][] travelSeconds = new long[nodeCount][nodeCount];

        for (int fromNode = 0; fromNode < nodeCount; fromNode++) {
            for (int toNode = 0; toNode < nodeCount; toNode++) {
                if (fromNode != toNode) {
                    distanceMeters[fromNode][toNode] = DISTANCE_METERS;
                    travelSeconds[fromNode][toNode] = TRAVEL_SECONDS;
                }
            }
        }

        return new RoadMatrix(
                "fixed_test",
                input.warehouse().id(),
                taskIds,
                distanceMeters,
                travelSeconds
        );
    }

    private String fetchDrivingLegs(List<String> origins, String destination) {
        return amapClient.get("/v3/distance", java.util.Map.of(
                "origins", String.join("|", origins),
                "destination", destination,
                "type", "1"
        ));
    }

    private RoadLeg[] parseDrivingLegs(String responseJson, int originCount) {
        if (responseJson == null || responseJson.isBlank()) {
            throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
        }

        try {
            JsonNode responseBody = objectMapper.readTree(responseJson);
            JsonNode distanceResults = responseBody.path("results");

            if (!"1".equals(responseBody.path("status").asText())
                    || !distanceResults.isArray()
                    || distanceResults.size() != originCount
            ) {
                throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
            }

            RoadLeg[] legsByOrigin = new RoadLeg[originCount];
            for (JsonNode distanceResult : distanceResults) {
                int originIndex = Integer.parseInt(distanceResult.path("origin_id").asText()) - 1;

                if (originIndex < 0 || originIndex >= originCount
                        || legsByOrigin[originIndex] != null
                        || distanceResult.hasNonNull("code")) {
                    throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
                }

                long distanceMeters = Long.parseLong(distanceResult.path("distance").asText());
                long travelSeconds = Long.parseLong(distanceResult.path("duration").asText());

                if (distanceMeters < 0 || travelSeconds < 0) {
                    throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
                }

                legsByOrigin[originIndex] = new RoadLeg(distanceMeters, travelSeconds);
            }

            return legsByOrigin;
        } catch (JacksonException | NumberFormatException e) {
            throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
        }

    }

    private RoadMatrix buildAmapMatrix(PlanningInputSnapshot input) {
        List<Long> taskIds = new ArrayList<>();
        List<String> coordinates = new ArrayList<>();

        var warehouse = input.warehouse();
        coordinates.add(toAmapCoordinate(warehouse.longitude(), warehouse.latitude()));

        for (var task : input.tasks()) {
            taskIds.add(task.id());
            coordinates.add(toAmapCoordinate(task.longitude(), task.latitude()));
        }

        int nodeCount = coordinates.size();
        long[][] distanceMeters = new long[nodeCount][nodeCount];
        long[][] travelSeconds = new long[nodeCount][nodeCount];

        for (int toNode = 0; toNode < nodeCount; toNode++) {
            String destination = coordinates.get(toNode);
            List<String> origins = new ArrayList<>();
            List<Integer> fromNodes = new ArrayList<>();

            for (int fromNode = 0; fromNode < nodeCount; fromNode++) {
                String origin = coordinates.get(fromNode);
                if (origin.equals(destination)) continue;

                origins.add(origin);
                fromNodes.add(fromNode);
            }

            for (int offset = 0; offset < origins.size(); offset += AMAP_MAX_ORIGINS_PER_REQUEST) {
                int batchEnd = Math.min(offset + AMAP_MAX_ORIGINS_PER_REQUEST, origins.size());
                List<String> originBatch = origins.subList(offset, batchEnd);

                RoadLeg[] drivingLegs = parseDrivingLegs(fetchDrivingLegs(originBatch, destination),originBatch.size());

                for (int legIndex = 0; legIndex < drivingLegs.length; legIndex++) {
                    int fromNode = fromNodes.get(offset + legIndex);
                    distanceMeters[fromNode][toNode] = drivingLegs[legIndex].distanceMeters();
                    travelSeconds[fromNode][toNode] = drivingLegs[legIndex].travelSeconds();
                }
            }
        }

        return new RoadMatrix(
                "amap_driving",
                warehouse.id(),
                List.copyOf(taskIds),
                distanceMeters,
                travelSeconds
        );
    }

    private String toAmapCoordinate(BigDecimal longitude, BigDecimal latitude) {
        return longitude.setScale(6, RoundingMode.HALF_UP).toPlainString()
                + ","
                + latitude.setScale(6, RoundingMode.HALF_UP).toPlainString();
    }



}
