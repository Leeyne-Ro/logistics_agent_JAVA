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
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

@Service
public class PlanningJobProcessor {
    @Value("${app.planning.amap.key:}")
    private String amapKey;
    @Value("${app.planning.amap.enabled:false}")
    private boolean amapEnabled;

    private static final Logger log = LoggerFactory.getLogger(PlanningJobProcessor.class);
    private static final int DISTANCE_METERS = 1_000;   // 模拟路程
    private static final int TRAVEL_SECONDS = 600;      // 模拟路程时间
    private static final int AMAP_MAX_ORIGINS_PER_REQUEST = 100;

    private final PlanningJobMapper planningJobMapper;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transaction;
    private final FixedMatrixPlanningSolver solver = new FixedMatrixPlanningSolver();

    private record RoadLeg(long distanceMeters, long travelSeconds) {}

    public PlanningJobProcessor(PlanningJobMapper planningJobMapper, ObjectMapper objectMapper, PlatformTransactionManager transactionManager) {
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
            PlanningInputSnapshot input = objectMapper.readValue(inputSnapshot, PlanningInputSnapshot.class);
            if (input == null || input.warehouse() == null || input.departureAt() == null
                    || input.tasks() == null || input.tasks().isEmpty()
                    || input.capacity() == null || input.capacity().isEmpty()) {
                throw new IllegalStateException("Incomplete planning input snapshot");
            }

            failureReason = ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE.name();
            RoadMatrix matrix = amapEnabled ? buildAmapMatrix(input) : build(input);
            failureReason = "PLANNING_SOLVER_FAILED";
            FixedMatrixPlanningSolver.Result result = solver.solveWithOrTools(input, matrix);

            failureReason = "PLANNING_RESULT_SAVE_FAILED";
            String matrixJSON = objectMapper.writeValueAsString(matrix);
            String resultJSON = objectMapper.writeValueAsString(result);

            // 保存事物
            transaction.executeWithoutResult(status -> {
                if (planningJobMapper.markSucceeded(
                        claim.jobId(),
                        claim.executionToken(),
                        matrixJSON
                ) != 1
                ) return;

                if (planningJobMapper.insertResult(claim.jobId(), resultJSON) != 1) {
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

        for (int from = 0; from < nodeCount; from++) {
            for (int to = 0; to < nodeCount; to++) {
                if (from != to) {
                    distanceMeters[from][to] = DISTANCE_METERS;
                    travelSeconds[from][to] = TRAVEL_SECONDS;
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
        if (amapKey.isBlank()) {
            throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
        }

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(3_000);
        requestFactory.setReadTimeout(5_000);

        RestClient client = RestClient.builder()
                .baseUrl("https://restapi.amap.com")
                .requestFactory(requestFactory)
                .build();

        try {
            return client.get()
                    .uri(uri -> uri.path("/v3/distance")
                            .queryParam("origins", String.join("|", origins))
                            .queryParam("destination", destination)
                            .queryParam("type", 1)
                            .queryParam("key", amapKey)
                            .build())
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException e) {
            throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
        }
    }

    private RoadLeg[] parseDrivingLegs(String res, int originCount) {
        if (res == null || res.isBlank()) {
            throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
        }

        try {
            JsonNode body = objectMapper.readTree(res);
            JsonNode results = body.path("results");

            if (!"1".equals(body.path("status").asText())
                    || !results.isArray()
                    || results.size() != originCount
            ) {
                throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
            }

            RoadLeg[] legsByOrigin = new RoadLeg[originCount];
            for (JsonNode item : results) {
                int index = Integer.parseInt(item.path("origin_id").asText()) - 1;

                if (index < 0 || index >= originCount
                        || legsByOrigin[index] != null
                        || item.hasNonNull("code")) {
                    throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
                }

                long distanceMeters = Long.parseLong(item.path("distance").asText());
                long travelSeconds = Long.parseLong(item.path("duration").asText());

                if (distanceMeters < 0 || travelSeconds < 0) {
                    throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
                }

                legsByOrigin[index] = new RoadLeg(distanceMeters, travelSeconds);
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

        for (int to = 0; to < nodeCount; to++) {
            String destination = coordinates.get(to);
            List<String> origins = new ArrayList<>();
            List<Integer> fromNodes = new ArrayList<>();

            for (int from = 0; from < nodeCount; from++) {
                String origin = coordinates.get(from);
                if (origin.equals(destination)) continue;

                origins.add(origin);
                fromNodes.add(from);
            }

            for (int offset = 0; offset < origins.size(); offset += AMAP_MAX_ORIGINS_PER_REQUEST) {
                int end = Math.min(offset + AMAP_MAX_ORIGINS_PER_REQUEST, origins.size());
                List<String> batch = origins.subList(offset, end);

                RoadLeg[] legs = parseDrivingLegs(fetchDrivingLegs(batch, destination),batch.size());

                for (int i = 0; i < legs.length; i++) {
                    int from = fromNodes.get(offset + i);
                    distanceMeters[from][to] = legs[i].distanceMeters();
                    travelSeconds[from][to] = legs[i].travelSeconds();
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
