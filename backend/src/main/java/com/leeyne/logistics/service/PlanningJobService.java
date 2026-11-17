package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.request.PlanningSubmitRequest;
import com.leeyne.logistics.dto.response.PlanningJobListItem;
import com.leeyne.logistics.dto.response.TaskResponse;
import com.leeyne.logistics.entity.*;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.*;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.security.LoginUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
public class PlanningJobService {

    @Value("${app.planning.amap.key:}")
    private String amapKey;

    private final RestClient amapClient;
    private final TaskMapper taskMapper;
    private final VehicleMapper vehicleMapper;
    private final UserMapper userMapper;
    private final CurrentAccount currentAccount;
    private final WarehouseMapper warehouseMapper;
    private final PlanningJobMapper planningJobMapper;
    private final ObjectMapper objectMapper;
    private final MessageSource messageSource;

    private record SelectedCapacity(Vehicle vehicle, User driver, OffsetDateTime latestReturnAt) {}     // 运力

    // 规划输入涉及到的快照，仓库、任务、运力
    record PlanningInputSnapshot(
            WarehouseSnapshot warehouse,        // 仓库
            LocalDate businessDate,             // 配送日期
            OffsetDateTime departureAt,         // 出发时间
            List<TaskSnapshot> tasks,           // 配送任务
            List<CapacitySnapshot> capacity     // 运力
    ) {}

    record WarehouseSnapshot(long id, int version, BigDecimal longitude, BigDecimal latitude) {}

    record TaskSnapshot(
            long id,
            int version,
            BigDecimal longitude,
            BigDecimal latitude,
            BigDecimal weightKg,
            BigDecimal volumeM3,
            OffsetDateTime receiveStartAt,
            OffsetDateTime receiveEndAt,
            int serviceDurationSeconds
    ) {}

    record CapacitySnapshot(
            long vehicleId,
            int vehicleVersion,
            long driverId,
            int driverVersion,
            BigDecimal capacityWeightKg,
            BigDecimal capacityVolumeM3,
            OffsetDateTime latestReturnAt
    ) {}

    private record MapPoint(Long taskId, BigDecimal longitude, BigDecimal latitude) {}

    private record MapRoute(long vehicleId, List<MapPoint> stops, List<List<List<BigDecimal>>> segments) {}

    public PlanningJobService(TaskMapper taskMapper, VehicleMapper vehicleMapper, UserMapper userMapper, CurrentAccount currentAccount, WarehouseMapper warehouseMapper, PlanningJobMapper planningJobMapper, ObjectMapper objectMapper, MessageSource messageSource) {
        this.taskMapper = taskMapper;
        this.vehicleMapper = vehicleMapper;
        this.userMapper = userMapper;
        this.currentAccount = currentAccount;
        this.warehouseMapper = warehouseMapper;
        this.planningJobMapper = planningJobMapper;
        this.objectMapper = objectMapper;
        this.messageSource = messageSource;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(3_000);
        requestFactory.setReadTimeout(5_000);

        this.amapClient = RestClient.builder()
                .baseUrl("https://restapi.amap.com")
                .requestFactory(requestFactory)
                .build();
    }

    private void validateSelections(PlanningSubmitRequest request) {

        // 检查重复选择，以及每组最晚返仓时间是否晚于统一出发时间
        if (new HashSet<>(request.taskIds()).size() != request.taskIds().size()) {
            throw new BusinessException(ErrorCode.PLANNING_DUPLICATE_TASK);
        }

        Set<Long> vehicleIds = new HashSet<>();
        Set<Long> driverIds = new HashSet<>();

        for (var selection : request.vehicles()) {
            if (!vehicleIds.add(selection.vehicleId())) {
                throw new BusinessException(ErrorCode.PLANNING_DUPLICATE_VEHICLE);
            }
            if (!driverIds.add(selection.driverId())) {
                throw new BusinessException(ErrorCode.PLANNING_DUPLICATE_DRIVER);
            }

            if (!selection.latestReturnAt().isAfter(request.plannedDepartureAt())) {
                throw new BusinessException(ErrorCode.PLANNING_RETURN_TIME_INVALID);
            }
        }
    }

    private List<Task> loadSelectedTasks(List<Long> taskIds) {
        List<Task> tasks = taskMapper.findByIds(taskIds);
        if (tasks.size() != taskIds.size()) {
            throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
        }
        return tasks;
    }

    // 确认仓库，用第一个任务的仓库检查当前用户的权限，剩下的任务要属于同一个仓库
    private long resolveSelectedWarehouse(List<Task> tasks, LoginUser loginUser) {
        Long warehouseId = tasks.getFirst().getWarehouseId();
        TaskService.resolveTaskWarehouseId(loginUser, warehouseId);

        for (Task task : tasks) {
            if (!warehouseId.equals(task.getWarehouseId())) {
                throw new BusinessException(ErrorCode.PLANNING_TASK_WAREHOUSE_MISMATCH);
            }
        }
        return warehouseId;
    }

    // 验证任务条件
    private LocalDate validateTasksForNewJob(List<Task> tasks) {
        LocalDate businessDate = tasks.getFirst().getBusinessDate();

        for (Task task : tasks) {
            if (!businessDate.equals(task.getBusinessDate())) {
                throw new BusinessException(ErrorCode.PLANNING_TASK_DATE_MISMATCH);
            }

            if (!"ready".equals(task.getStatus()) || task.getBatchId() != null || task.getRouteId() != null) {
                throw new BusinessException(ErrorCode.PLANNING_TASK_NOT_READY);
            }
        }
        return businessDate;
    }

    private List<SelectedCapacity> loadSelectedCapacity(long warehouseId, List<PlanningSubmitRequest.VehicleSelection> selections) {
        List<Long> vehicleIds = selections.stream()
                .map(PlanningSubmitRequest.VehicleSelection::vehicleId).toList();
        List<Long> driverIds = selections.stream()
                .map(PlanningSubmitRequest.VehicleSelection::driverId).toList();

        Map<Long, Vehicle> vehiclesById = new HashMap<>();
        Map<Long, User> usersById = new HashMap<>();

        for (Vehicle vehicle : vehicleMapper.findByIds(vehicleIds)) {
            vehiclesById.put(vehicle.getId(), vehicle);
        }
        for (User user : userMapper.findByIds(driverIds)) {
            usersById.put(user.getId(), user);
        }

        List<SelectedCapacity> capacity = new ArrayList<>();

        for (var selection : selections) {
            Vehicle vehicle = vehiclesById.get(selection.vehicleId());
            User driver = usersById.get(selection.driverId());

            if (vehicle == null || !Objects.equals(vehicle.getWarehouseId(), warehouseId)
                    || !Boolean.TRUE.equals(vehicle.getEnabled())) {
                throw new BusinessException(ErrorCode.PLANNING_VEHICLE_UNAVAILABLE);
            }
            if (driver == null || !Objects.equals(driver.getWarehouseId(), warehouseId)
                    || !Boolean.TRUE.equals(driver.getEnabled())
                    || !"driver".equals(driver.getRole())) {
                throw new BusinessException(ErrorCode.PLANNING_DRIVER_UNAVAILABLE);
            }
            capacity.add(new SelectedCapacity(vehicle, driver, selection.latestReturnAt()));
        }
        return capacity;
    }

    private PlanningInputSnapshot buildInputSnapshot(
            Warehouse warehouse,
            LocalDate businessDate,
            OffsetDateTime departureAt,
            List<Task> tasks,
            List<SelectedCapacity> selections
    ) {
        // 仓库
        var origin = new WarehouseSnapshot(
                warehouse.getId(),
                warehouse.getVersion(),
                warehouse.getLongitude(),
                warehouse.getLatitude()
        );

        // 任务
        List<TaskSnapshot> taskSnapshots = tasks.stream().map(task -> new TaskSnapshot(
                task.getId(),
                task.getVersion(),
                task.getLongitude(),
                task.getLatitude(),
                task.getWeightKg(),
                task.getVolumeM3(),
                task.getReceiveWindowStart().atOffset(ZoneOffset.UTC),
                task.getReceiveWindowEnd().atOffset(ZoneOffset.UTC),
                task.getServiceDurationSeconds()
        )).toList();

        // 运力
        List<CapacitySnapshot> capacitySnapshots = new ArrayList<>();
        for (SelectedCapacity selection : selections) {
            Vehicle vehicle = selection.vehicle();
            User driver = selection.driver();

            capacitySnapshots.add(new CapacitySnapshot(
                    vehicle.getId(),
                    vehicle.getVersion(),
                    driver.getId(),
                    driver.getVersion(),
                    vehicle.getCapacityWeightKg(),
                    vehicle.getCapacityVolumeM3(),
                    selection.latestReturnAt().withOffsetSameInstant(ZoneOffset.UTC)
            ));
        }

        // 组织返回
        return new PlanningInputSnapshot(
                origin,
                businessDate,
                departureAt.withOffsetSameInstant(ZoneOffset.UTC),
                taskSnapshots,
                List.copyOf(capacitySnapshots)
        );
    }

    private String computeRequestHash(PlanningSubmitRequest request) {
        // 固定文本格式
        StringBuilder input = new StringBuilder("v1\n");
        input.append("departure=")
                .append(request.plannedDepartureAt().toInstant())
                .append("\n");

        for (Long taskId : request.taskIds().stream().sorted().toList()) {
            input.append("taskId=").append(taskId).append("\n");
        }

        var selections = request.vehicles().stream()
                .sorted(Comparator.comparingLong(PlanningSubmitRequest.VehicleSelection::vehicleId))
                .toList();

        for (var selection : selections) {
            input.append("capacity=")
                    .append(selection.vehicleId()).append(",")
                    .append(selection.driverId()).append(",")
                    .append(selection.latestReturnAt().toInstant())
                    .append("\n");
        }

        // 计算hash
        try{
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(input.toString().getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(hash);
        }catch (NoSuchAlgorithmException e){
            throw new IllegalStateException("SHA-256 不可用",e);
        }
    }
    
    // 锁定仓库 → 检查请求键 → 锁定并校验任务 → 保存作业 → 更新规划标记
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PlanningJob submit(PlanningSubmitRequest request) {
        validateSelections(request);

        LoginUser loginUser = currentAccount.getLoginUser();
        // 检查权限
        List<Task> selectedTasks = loadSelectedTasks(request.taskIds());
        long warehouseId = resolveSelectedWarehouse(selectedTasks, loginUser);
        String requestHash = computeRequestHash(request);

        // 锁仓库
        Warehouse warehouse = warehouseMapper.getWarehouseByIdForUpdate(warehouseId);
        if (warehouse == null) {
            throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
        }

        PlanningJob existing = planningJobMapper.findByRequestKey(warehouseId, request.requestKey());
        if (existing != null) {
            if (!requestHash.equals(existing.getRequestHash())) {
                throw new BusinessException(ErrorCode.PLANNING_REQUEST_KEY_CONFLICT);
            }
            return existing;
        }

        // 检查新作业的条件。 重新读取并锁定任务
        if (!Boolean.TRUE.equals(warehouse.getEnabled())) {
            throw new BusinessException(ErrorCode.WAREHOUSE_DISABLED);
        }
        if (!request.plannedDepartureAt().toInstant().isAfter(Instant.now())) {
            throw new BusinessException(ErrorCode.PLANNING_DEPARTURE_TIME_INVALID);
        }

        List<Task> lockedTasks = taskMapper.findByIdsForUpdate(request.taskIds());
        if (lockedTasks.size() != request.taskIds().size()) {
            throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
        }
        if (resolveSelectedWarehouse(lockedTasks, loginUser) != warehouseId) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        LocalDate businessDate = validateTasksForNewJob(lockedTasks);
        var capacity = loadSelectedCapacity(warehouseId, request.vehicles());

        // 保存快照
        var snapshot = buildInputSnapshot(
                warehouse,
                businessDate,
                request.plannedDepartureAt(),
                lockedTasks,
                capacity
        );

        // 保存作业，更新任务的规划历史
        PlanningJob job = new PlanningJob();
        job.setWarehouseId(warehouseId);
        job.setBusinessDate(businessDate);
        job.setRequestedBy(loginUser.getId());
        job.setRequestKey(request.requestKey());
        job.setRequestHash(requestHash);
        job.setTaskCount(lockedTasks.size());
        job.setPlannedDepartureAt(
                request.plannedDepartureAt()
                        .withOffsetSameInstant(ZoneOffset.UTC)
                        .toLocalDateTime()
        );
        job.setInputSnapshot(objectMapper.writeValueAsString(snapshot));        // JSON格式
        job.setSolverOptions("{}");

        // 开始规划
        if (planningJobMapper.insertQueued(job) != 1 || job.getId() == null) {
            throw new IllegalStateException("写入规划作业失败");
        }

        taskMapper.markPlanningSubmitted(request.taskIds());

        // 回读作业，拿到数据库生成的状态和创建时间
        PlanningJob saved = planningJobMapper.findByRequestKey(warehouseId, request.requestKey());
        if (saved == null) {
            throw new IllegalStateException("写入后无法读取规划作业");
        }
        return saved;

    }

    private Long resolveListWarehouseId(Long requestedWarehouseId) {
        LoginUser loginUser = currentAccount.getLoginUser();

        if (requestedWarehouseId != null && requestedWarehouseId <= 0) {
            throw new BusinessException(ErrorCode.WAREHOUSE_ID_INVALID);
        }

        if ("system_admin".equals(loginUser.getRole())) return requestedWarehouseId;

        return TaskService.resolveTaskWarehouseId(loginUser, requestedWarehouseId);
    }
    
    @Transactional(readOnly = true)
    public PageResponse<PlanningJobListItem> getJobPage(Long warehouseId, int page, int size) {
        if (page < 1) {
            throw new BusinessException(ErrorCode.PAGE_NUMBER_INVALID);
        }
        if (size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.PAGE_SIZE_INVALID);
        }

        Long queryWarehouseId = resolveListWarehouseId(warehouseId);
        long offset = (page - 1L) * size;

        long total = planningJobMapper.countByWarehouse(queryWarehouseId);

        String failureMessage = messageSource.getMessage("PROCESSING_FAILED", null, LocaleContextHolder.getLocale());

        List<PlanningJobListItem> records = planningJobMapper.selectPage(queryWarehouseId, offset, size)
                .stream()
                .map(job -> PlanningJobListItem.from(
                        job,
                        "failed".equals(job.getStatus()) ? failureMessage : null
                )).toList();

        return new PageResponse<>(records, total, page, size, Math.ceilDiv(total, size));
    }

    private PlanningJob requireAccessibleJob(long jobId) {
        if (jobId <= 0) {
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT);
        }

        PlanningJob job = planningJobMapper.findJobById(jobId);
        if (job == null) {
            throw new BusinessException(ErrorCode.PLANNING_JOB_NOT_FOUND);
        }

        TaskService.resolveTaskWarehouseId(currentAccount.getLoginUser(), job.getWarehouseId());
        return job;
    }

    @Transactional(readOnly = true)
    public JsonNode getJobResult(long jobId) {
        PlanningJob job = requireAccessibleJob(jobId);

        if ("failed".equals(job.getStatus())) {
            ObjectNode result = failedJobResult(job);
            ObjectNode reasons = result.putObject("unassignedReasons");
            for (JsonNode id : result.path("unassignedTaskIds")) {
                reasons.put(Long.toString(id.asLong()), result.path("errorMessage").asText());
            }
            return withUnassignedTasks(result, job.getWarehouseId());
        }

        if (!"succeeded".equals(job.getStatus())) {
            throw new BusinessException(ErrorCode.PLANNING_RESULT_NOT_READY);
        }

        String snapshot = planningJobMapper.findResultSnapshot(jobId);
        if (snapshot == null) {
            throw new IllegalStateException("Succeeded planning job has no result");
        }

        ObjectNode result = (ObjectNode) objectMapper.readTree(snapshot);
        addRouteLabels(result, job.getWarehouseId());
        addUnassignedReasons(result, job);
        return withUnassignedTasks(result, job.getWarehouseId());
    }

    private void addRouteLabels(ObjectNode result, long warehouseId) {
        Set<Long> vehicleIds = new HashSet<>();
        Set<Long> driverIds = new HashSet<>();
        Set<Long> taskIds = new HashSet<>();
        for (JsonNode route : result.path("routes")) {
            vehicleIds.add(route.path("vehicleId").asLong());
            driverIds.add(route.path("driverId").asLong());
            for (JsonNode stop : route.path("stops")) taskIds.add(stop.path("taskId").asLong());
        }
        Map<Long, String> names = new HashMap<>();
        Map<Long, String> plates = new HashMap<>();
        if (!vehicleIds.isEmpty()) {
            for (Vehicle vehicle : vehicleMapper.findByIds(List.copyOf(vehicleIds))) {
                plates.put(vehicle.getId(), vehicle.getPlateNumber());
            }
        }
        if (!driverIds.isEmpty()) {
            for (User driver : userMapper.findByIds(List.copyOf(driverIds))) {
                names.put(driver.getId(), driver.getName());
            }
        }
        Map<Long, String> codes = new HashMap<>();
        if (!taskIds.isEmpty()) {
            for (Task task : taskMapper.findDetailsByIds(warehouseId, List.copyOf(taskIds))) {
                codes.put(task.getId(), TaskResponse.from(task).displayCode());
            }
        }
        for (JsonNode route : result.path("routes")) {
            ((ObjectNode) route).put("vehiclePlateNumber", plates.get(route.path("vehicleId").asLong()));
            ((ObjectNode) route).put("driverName", names.get(route.path("driverId").asLong()));
            for (JsonNode stop : route.path("stops")) {
                ((ObjectNode) stop).put("taskDisplayCode", codes.get(stop.path("taskId").asLong()));
            }
        }
    }

    private void addUnassignedReasons(ObjectNode result, PlanningJob job) {
        ObjectNode reasons = result.putObject("unassignedReasons");
        if (result.path("unassignedTaskIds").isEmpty()) return;
        var input = objectMapper.readValue(job.getInputSnapshot(), PlanningInputSnapshot.class);
        String matrixSnapshot = planningJobMapper.findMatrixSnapshot(job.getId());
        RoadMatrix matrix = matrixSnapshot == null ? null : objectMapper.readValue(matrixSnapshot, RoadMatrix.class);
        Map<Long, TaskSnapshot> tasks = new HashMap<>();
        for (TaskSnapshot task : input.tasks()) tasks.put(task.id(), task);

        for (JsonNode id : result.path("unassignedTaskIds")) {
            TaskSnapshot task = tasks.get(id.asLong());
            String reason = "PLANNING_UNASSIGNED_SEARCH";
            if (task != null) {
                var capable = input.capacity().stream().filter(capacity ->
                        task.weightKg().compareTo(capacity.capacityWeightKg()) <= 0
                                && task.volumeM3().compareTo(capacity.capacityVolumeM3()) <= 0).toList();
                if (capable.isEmpty()) {
                    reason = "PLANNING_UNASSIGNED_CAPACITY";
                } else if (matrix != null) {
                    int node = matrix.taskIds().indexOf(task.id()) + 1;
                    if (node > 0) {
                        var arrival = input.departureAt().plusSeconds(matrix.travelSeconds()[0][node]);
                        var start = arrival.isBefore(task.receiveStartAt()) ? task.receiveStartAt() : arrival;
                        var finish = start.plusSeconds(task.serviceDurationSeconds());
                        var returnAt = finish.plusSeconds(matrix.travelSeconds()[node][0]);
                        if (finish.isAfter(task.receiveEndAt())) {
                            reason = "PLANNING_UNASSIGNED_WINDOW";
                        } else if (capable.stream().noneMatch(capacity -> !returnAt.isAfter(capacity.latestReturnAt()))) {
                            reason = "PLANNING_UNASSIGNED_RETURN";
                        }
                    }
                }
            }
            reasons.put(Long.toString(id.asLong()), messageSource.getMessage(reason, null, LocaleContextHolder.getLocale()));
        }
    }

    public JsonNode getJobMapData(long jobId) {
        PlanningJob job = requireAccessibleJob(jobId);
        if (!"succeeded".equals(job.getStatus())) {
            throw new BusinessException(ErrorCode.PLANNING_RESULT_NOT_READY);
        }

        String snapshot = planningJobMapper.findResultSnapshot(jobId);
        if (snapshot == null) {
            throw new IllegalStateException("Succeeded planning job has no result");
        }

        var result = objectMapper.readValue(snapshot, FixedMatrixPlanningSolver.Result.class);
        List<MapRoute> routes = new ArrayList<>();

        if ("amap_driving".equals(result.source()) && !result.routes().isEmpty()) {
            var input = objectMapper.readValue(job.getInputSnapshot(), PlanningInputSnapshot.class);
            for (var route : result.routes()) {
                routes.add(buildMapRoute(input, route));
            }
        }

        ObjectNode mapData = objectMapper.createObjectNode();
        mapData.put("jobId", jobId);
        mapData.put("source", result.source());
        mapData.set("routes", objectMapper.valueToTree(routes));
        return mapData;
    }

    private List<MapPoint> routeMapPoints(PlanningInputSnapshot input, FixedMatrixPlanningSolver.Route route) {
        Map<Long, TaskSnapshot> tasksById = new HashMap<>();
        for (TaskSnapshot task : input.tasks()) {
            tasksById.put(task.id(), task);
        }

        WarehouseSnapshot warehouse = input.warehouse();
        MapPoint depot = new MapPoint(null, warehouse.longitude(), warehouse.latitude());

        List<MapPoint> points = new ArrayList<>();
        points.add(depot);

        for (var stop : route.stops()) {
            TaskSnapshot task = tasksById.get(stop.taskId());
            if (task == null) {
                throw new IllegalStateException("Route stop is missing from the planning snapshot");
            }
            points.add(new MapPoint(task.id(), task.longitude(), task.latitude()));
        }

        points.add(depot);
        return List.copyOf(points);
    }

    private MapRoute buildMapRoute(PlanningInputSnapshot input, FixedMatrixPlanningSolver.Route route) {
        List<MapPoint> stops = routeMapPoints(input, route);
        List<List<List<BigDecimal>>> segments = new ArrayList<>();

        for (int i = 1; i < stops.size(); i++) {
            List<List<BigDecimal>> segment = fetchRoadPolyline(stops.get(i - 1), stops.get(i));

            if (!segment.isEmpty()) segments.add(segment);
        }

        return new MapRoute(route.vehicleId(), stops, List.copyOf(segments));
    }

    private List<List<BigDecimal>> parseRoadPolyline(JsonNode body) {
        JsonNode steps = body.path("route").path("paths").path(0).path("steps");
        if (!"1".equals(body.path("status").asText()) || !steps.isArray()) {
            throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
        }

        List<List<BigDecimal>> points = new ArrayList<>();

        try {
            for (JsonNode step : steps) {
                for (String coordinate : step.path("polyline").asText().split(";")) {
                    String[] pair = coordinate.split(",", -1);
                    if (pair.length != 2) {
                        throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
                    }

                    List<BigDecimal> point = List.of(
                            new BigDecimal(pair[0]).stripTrailingZeros(),
                            new BigDecimal(pair[1]).stripTrailingZeros()
                    );

                    if (points.isEmpty() || !points.getLast().equals(point)) {
                        points.add(point);
                    }
                }
            }
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
        }

        if (points.size() < 2) {
            throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
        }

        return List.copyOf(points);
    }

    private List<List<BigDecimal>> fetchRoadPolyline(MapPoint from, MapPoint to) {
        String origin = toAmapCoordinate(from);
        String destination = toAmapCoordinate(to);

        if (origin.equals(destination)) return List.of();

        if (amapKey.isBlank()) {
            throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
        }

        try {
            String response = amapClient.get()
                    .uri(uri -> uri.path("/v5/direction/driving")
                            .queryParam("origin", origin)
                            .queryParam("destination", destination)
                            .queryParam("strategy", 0)
                            .queryParam("show_fields", "polyline")
                            .queryParam("key", amapKey)
                            .build())
                    .retrieve()
                    .body(String.class);

            if (response == null || response.isBlank()) {
                throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
            }

            return parseRoadPolyline(objectMapper.readTree(response));
        } catch (RestClientException | JacksonException e) {
            throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
        }
    }

    private String toAmapCoordinate(MapPoint point) {
        return point.longitude().setScale(6, RoundingMode.HALF_UP).toPlainString()
                + ","
                + point.latitude().setScale(6, RoundingMode.HALF_UP).toPlainString();
    }

    private ObjectNode failedJobResult(PlanningJob job) {
        Locale locale = LocaleContextHolder.getLocale();
        String unknownReason = messageSource.getMessage("PLANNING_FAILURE_REASON_UNAVAILABLE", null, locale);
        String stopReason = job.getStopReason();
        String failureMessage = stopReason == null || "PROCESSING_FAILED".equals(stopReason)
                ? unknownReason
                : messageSource.getMessage(stopReason, null, unknownReason, locale);

        var result = objectMapper.createObjectNode();
        result.put("status", "failed");
        result.put("errorMessage", failureMessage);
        result.putArray("routes");
        var unassigned = result.putArray("unassignedTaskIds");
        for (JsonNode task : objectMapper.readTree(job.getInputSnapshot()).path("tasks")) {
            JsonNode taskId = task.path("id");
            if (taskId.isIntegralNumber()) {
                unassigned.add(taskId.asLong());
            }
        }
        return result;
    }

    private JsonNode withUnassignedTasks(ObjectNode result, long warehouseId) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode id : result.path("unassignedTaskIds")) {
            ids.add(id.asLong());
        }
        List<TaskResponse> tasks = ids.isEmpty() ? List.of() : taskMapper.findDetailsByIds(warehouseId, ids)
                .stream().map(TaskResponse::from).toList();
        result.set("unassignedTasks", objectMapper.valueToTree(tasks));
        return result;
    }

}
