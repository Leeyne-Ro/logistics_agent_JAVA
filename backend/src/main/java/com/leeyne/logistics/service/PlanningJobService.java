package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.request.PlanningSubmitRequest;
import com.leeyne.logistics.dto.response.PlanningAdoptResponse;
import com.leeyne.logistics.dto.response.PlanningJobResponse;
import com.leeyne.logistics.dto.response.TaskResponse;
import com.leeyne.logistics.entity.*;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.*;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.security.LoginUser;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class PlanningJobService {
    private final AmapClient amapClient;
    private final TaskMapper taskMapper;
    private final VehicleMapper vehicleMapper;
    private final UserMapper userMapper;
    private final CurrentAccount currentAccount;
    private final WarehouseMapper warehouseMapper;
    private final PlanningJobMapper planningJobMapper;
    private final ObjectMapper objectMapper;
    private final MessageSource messageSource;
    private final DispatchBatchMapper dispatchBatchMapper;
    private final RouteMapper routeMapper;
    private final TransactionTemplate adoptionTransaction;
    private final OperationLogMapper operationLogMapper;
    private static final DateTimeFormatter BATCH_ADOPTION_TIME =
            DateTimeFormatter.ofPattern("MMddHHmmss", Locale.ROOT)
                    .withZone(ZoneId.of("Asia/Shanghai"));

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

    public PlanningJobService(AmapClient amapClient, TaskMapper taskMapper, VehicleMapper vehicleMapper, UserMapper userMapper, CurrentAccount currentAccount, WarehouseMapper warehouseMapper, PlanningJobMapper planningJobMapper, ObjectMapper objectMapper, MessageSource messageSource, DispatchBatchMapper dispatchBatchMapper, RouteMapper routeMapper, PlatformTransactionManager transactionManager, OperationLogMapper operationLogMapper) {
        this.amapClient = amapClient;
        this.taskMapper = taskMapper;
        this.vehicleMapper = vehicleMapper;
        this.userMapper = userMapper;
        this.currentAccount = currentAccount;
        this.warehouseMapper = warehouseMapper;
        this.planningJobMapper = planningJobMapper;
        this.objectMapper = objectMapper;
        this.messageSource = messageSource;
        this.dispatchBatchMapper = dispatchBatchMapper;
        this.routeMapper = routeMapper;
        this.adoptionTransaction = new TransactionTemplate(transactionManager);
        this.operationLogMapper = operationLogMapper;
        this.adoptionTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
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
        var warehouseSnapshot = new WarehouseSnapshot(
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
                warehouseSnapshot,
                businessDate,
                departureAt.withOffsetSameInstant(ZoneOffset.UTC),
                taskSnapshots,
                List.copyOf(capacitySnapshots)
        );
    }

    private String computeRequestHash(PlanningSubmitRequest request) {
        // 固定文本格式
        StringBuilder requestFingerprint = new StringBuilder("v1\n");
        requestFingerprint.append("departure=")
                .append(request.plannedDepartureAt().toInstant())
                .append("\n");

        for (Long taskId : request.taskIds().stream().sorted().toList()) {
            requestFingerprint.append("taskId=").append(taskId).append("\n");
        }

        var sortedSelections = request.vehicles().stream()
                .sorted(Comparator.comparingLong(PlanningSubmitRequest.VehicleSelection::vehicleId))
                .toList();

        for (var selection : sortedSelections) {
            requestFingerprint.append("capacity=")
                    .append(selection.vehicleId()).append(",")
                    .append(selection.driverId()).append(",")
                    .append(selection.latestReturnAt().toInstant())
                    .append("\n");
        }

        // 计算hash
        try{
            byte[] requestDigest = MessageDigest.getInstance("SHA-256")
                    .digest(requestFingerprint.toString().getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(requestDigest);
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

        PlanningJob existingJob = planningJobMapper.findByRequestKey(warehouseId, request.requestKey());
        if (existingJob != null) {
            if (!requestHash.equals(existingJob.getRequestHash())) {
                throw new BusinessException(ErrorCode.PLANNING_REQUEST_KEY_CONFLICT);
            }
            return existingJob;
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
        var selectedCapacity = loadSelectedCapacity(warehouseId, request.vehicles());

        // 保存快照
        var inputSnapshot = buildInputSnapshot(
                warehouse,
                businessDate,
                request.plannedDepartureAt(),
                lockedTasks,
                selectedCapacity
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
        job.setInputSnapshot(objectMapper.writeValueAsString(inputSnapshot));        // JSON格式
        job.setSolverOptions("{}");

        // 开始规划
        if (planningJobMapper.insertQueued(job) != 1 || job.getId() == null) {
            throw new IllegalStateException("写入规划作业失败");
        }

        taskMapper.markPlanningSubmitted(request.taskIds());

        // 回读作业，拿到数据库生成的状态和创建时间
        PlanningJob savedJob = planningJobMapper.findByRequestKey(warehouseId, request.requestKey());
        if (savedJob == null) {
            throw new IllegalStateException("写入后无法读取规划作业");
        }
        return savedJob;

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
    public PageResponse<PlanningJobResponse> getJobPage(Long warehouseId, int page, int size) {
        if (page < 1) {
            throw new BusinessException(ErrorCode.PAGE_NUMBER_INVALID);
        }
        if (size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.PAGE_SIZE_INVALID);
        }

        Long queryWarehouseId = resolveListWarehouseId(warehouseId);
        long offset = (page - 1L) * size;

        long totalJobs = planningJobMapper.countByWarehouse(queryWarehouseId);

        String failureMessage = messageSource.getMessage("PROCESSING_FAILED", null, LocaleContextHolder.getLocale());

        List<PlanningJobResponse> jobRecords = planningJobMapper.selectPage(queryWarehouseId, offset, size)
                .stream()
                .map(job -> PlanningJobResponse.from(
                        job,
                        "failed".equals(job.getStatus()) ? failureMessage : null
                )).toList();

        return new PageResponse<>(jobRecords, totalJobs, page, size, Math.ceilDiv(totalJobs, size));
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

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteJob(long jobId) {
        PlanningJob selectedJob = requireAccessibleJob(jobId);
        Long warehouseId = selectedJob.getWarehouseId();

        Warehouse warehouse = warehouseMapper.getWarehouseByIdForUpdate(warehouseId);
        if (warehouse == null) {
            throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
        }

        PlanningJob job = planningJobMapper.findJobByIdForUpdate(jobId);
        if (job == null) {
            throw new BusinessException(ErrorCode.PLANNING_JOB_NOT_FOUND);
        }

        if (!Objects.equals(warehouseId, job.getWarehouseId())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        planningJobMapper.deleteResultByJobId(jobId);

        if (planningJobMapper.deleteById(jobId) != 1) {
            throw new IllegalStateException("Planning job delete failed");
        }

        if (operationLogMapper.insertPlanningJobDelete(currentAccount.getLoginUser().getId(), job) != 1) {
            throw new IllegalStateException("Planning job deletion log insert failed");
        }
    }

    @Transactional(readOnly = true)
    public JsonNode getJobResult(long jobId) {
        PlanningJob job = requireAccessibleJob(jobId);

        if ("failed".equals(job.getStatus())) {
            ObjectNode resultNode = failedJobResult(job);
            ObjectNode unassignedReasons = resultNode.putObject("unassignedReasons");
            for (JsonNode taskIdNode : resultNode.path("unassignedTaskIds")) {
                unassignedReasons.put(Long.toString(taskIdNode.asLong()), resultNode.path("errorMessage").asText());
            }
            return withUnassignedTasks(resultNode, job.getWarehouseId());
        }

        if (!"succeeded".equals(job.getStatus())) {
            throw new BusinessException(ErrorCode.PLANNING_RESULT_NOT_READY);
        }

        String resultSnapshotJson = planningJobMapper.findResultSnapshot(jobId);
        if (resultSnapshotJson == null) {
            throw new IllegalStateException("Succeeded planning job has no result");
        }

        ObjectNode resultNode = (ObjectNode) objectMapper.readTree(resultSnapshotJson);
        addRouteLabels(resultNode, job.getWarehouseId());
        addUnassignedReasons(resultNode, job);
        return withUnassignedTasks(resultNode, job.getWarehouseId());
    }

    private void addRouteLabels(ObjectNode resultNode, long warehouseId) {
        Set<Long> vehicleIds = new HashSet<>();
        Set<Long> driverIds = new HashSet<>();
        Set<Long> taskIds = new HashSet<>();
        for (JsonNode routeNode : resultNode.path("routes")) {
            vehicleIds.add(routeNode.path("vehicleId").asLong());
            driverIds.add(routeNode.path("driverId").asLong());
            for (JsonNode stopNode : routeNode.path("stops")) taskIds.add(stopNode.path("taskId").asLong());
        }
        Map<Long, String> driverNamesById = new HashMap<>();
        Map<Long, String> vehiclePlatesById = new HashMap<>();
        if (!vehicleIds.isEmpty()) {
            for (Vehicle vehicle : vehicleMapper.findByIds(List.copyOf(vehicleIds))) {
                vehiclePlatesById.put(vehicle.getId(), vehicle.getPlateNumber());
            }
        }
        if (!driverIds.isEmpty()) {
            for (User driver : userMapper.findByIds(List.copyOf(driverIds))) {
                driverNamesById.put(driver.getId(), driver.getName());
            }
        }
        Map<Long, String> taskCodesById = new HashMap<>();
        if (!taskIds.isEmpty()) {
            for (Task task : taskMapper.findDetailsByIds(warehouseId, List.copyOf(taskIds))) {
                taskCodesById.put(task.getId(), TaskResponse.from(task).displayCode());
            }
        }
        for (JsonNode routeNode : resultNode.path("routes")) {
            ((ObjectNode) routeNode).put("vehiclePlateNumber", vehiclePlatesById.get(routeNode.path("vehicleId").asLong()));
            ((ObjectNode) routeNode).put("driverName", driverNamesById.get(routeNode.path("driverId").asLong()));
            for (JsonNode stopNode : routeNode.path("stops")) {
                ((ObjectNode) stopNode).put("taskDisplayCode", taskCodesById.get(stopNode.path("taskId").asLong()));
            }
        }
    }

    private void addUnassignedReasons(ObjectNode resultNode, PlanningJob job) {
        ObjectNode unassignedReasons = resultNode.putObject("unassignedReasons");
        if (resultNode.path("unassignedTaskIds").isEmpty()) return;
        var planningInput = objectMapper.readValue(job.getInputSnapshot(), PlanningInputSnapshot.class);
        String matrixSnapshot = planningJobMapper.findMatrixSnapshot(job.getId());
        RoadMatrix roadMatrix = matrixSnapshot == null ? null : objectMapper.readValue(matrixSnapshot, RoadMatrix.class);
        Map<Long, TaskSnapshot> tasksById = new HashMap<>();
        for (TaskSnapshot task : planningInput.tasks()) tasksById.put(task.id(), task);

        for (JsonNode taskIdNode : resultNode.path("unassignedTaskIds")) {
            TaskSnapshot task = tasksById.get(taskIdNode.asLong());
            String reasonCode = "PLANNING_UNASSIGNED_SEARCH";
            if (task != null) {
                var eligibleCapacity = planningInput.capacity().stream().filter(capacity ->
                        task.weightKg().compareTo(capacity.capacityWeightKg()) <= 0
                                && task.volumeM3().compareTo(capacity.capacityVolumeM3()) <= 0).toList();
                if (eligibleCapacity.isEmpty()) {
                    reasonCode = "PLANNING_UNASSIGNED_CAPACITY";
                } else if (roadMatrix != null) {
                    int taskNode = roadMatrix.taskIds().indexOf(task.id()) + 1;
                    if (taskNode > 0) {
                        var arrivalAt = planningInput.departureAt().plusSeconds(roadMatrix.travelSeconds()[0][taskNode]);
                        var serviceStartAt = arrivalAt.isBefore(task.receiveStartAt()) ? task.receiveStartAt() : arrivalAt;
                        var departureAt = serviceStartAt.plusSeconds(task.serviceDurationSeconds());
                        var returnAt = departureAt.plusSeconds(roadMatrix.travelSeconds()[taskNode][0]);
                        if (departureAt.isAfter(task.receiveEndAt())) {
                            reasonCode = "PLANNING_UNASSIGNED_WINDOW";
                        } else if (eligibleCapacity.stream().noneMatch(capacity -> !returnAt.isAfter(capacity.latestReturnAt()))) {
                            reasonCode = "PLANNING_UNASSIGNED_RETURN";
                        }
                    }
                }
            }
            unassignedReasons.put(Long.toString(taskIdNode.asLong()), messageSource.getMessage(reasonCode, null, LocaleContextHolder.getLocale()));
        }
    }

    public JsonNode getJobMapData(long jobId) {
        PlanningJob job = requireAccessibleJob(jobId);
        if (!"succeeded".equals(job.getStatus())) {
            throw new BusinessException(ErrorCode.PLANNING_RESULT_NOT_READY);
        }

        String savedMapJson = planningJobMapper.findMapSnapshot(jobId);
        if (savedMapJson != null) return objectMapper.readTree(savedMapJson);

        String resultSnapshotJson = planningJobMapper.findResultSnapshot(jobId);
        if (resultSnapshotJson == null) {
            throw new IllegalStateException("Succeeded planning job has no result");
        }

        var planningResult = objectMapper.readValue(resultSnapshotJson, FixedMatrixPlanningSolver.Result.class);
        List<MapRoute> mapRoutes = new ArrayList<>();

        if ("amap_driving".equals(planningResult.source()) && !planningResult.routes().isEmpty()) {
            var planningInput = objectMapper.readValue(job.getInputSnapshot(), PlanningInputSnapshot.class);
            for (var route : planningResult.routes()) {
                mapRoutes.add(buildMapRoute(planningInput, route));
            }
        }

        ObjectNode mapData = objectMapper.createObjectNode();
        mapData.put("jobId", jobId);
        mapData.put("source", planningResult.source());
        mapData.set("routes", objectMapper.valueToTree(mapRoutes));

        int persistedMapRows = planningJobMapper.saveMapSnapshotIfAbsent(jobId, objectMapper.writeValueAsString(mapData));

        if (persistedMapRows == 1) return mapData;

        String existingMapJson = planningJobMapper.findMapSnapshot(jobId);
        if (existingMapJson == null) {
            throw new BusinessException(ErrorCode.PLANNING_JOB_NOT_FOUND);
        }

        return objectMapper.readTree(existingMapJson);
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

        for (int stopIndex = 1; stopIndex < stops.size(); stopIndex++) {
            List<List<BigDecimal>> roadSegment = fetchRoadPolyline(stops.get(stopIndex - 1), stops.get(stopIndex));

            if (!roadSegment.isEmpty()) segments.add(roadSegment);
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
                    String[] coordinateParts = coordinate.split(",", -1);
                    if (coordinateParts.length != 2) {
                        throw new BusinessException(ErrorCode.PLANNING_ROAD_DATA_UNAVAILABLE);
                    }

                    List<BigDecimal> point = List.of(
                            new BigDecimal(coordinateParts[0]).stripTrailingZeros(),
                            new BigDecimal(coordinateParts[1]).stripTrailingZeros()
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

        String responseJson = amapClient.get("/v5/direction/driving", Map.of(
                "origin", origin,
                "destination", destination,
                "strategy", "0",
                "show_fields", "polyline"
        ));

        try {
            return parseRoadPolyline(objectMapper.readTree(responseJson));
        } catch (JacksonException e) {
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

        var resultNode = objectMapper.createObjectNode();
        resultNode.put("status", "failed");
        resultNode.put("errorMessage", failureMessage);
        resultNode.putArray("routes");
        var unassignedTaskIds = resultNode.putArray("unassignedTaskIds");
        for (JsonNode task : objectMapper.readTree(job.getInputSnapshot()).path("tasks")) {
            JsonNode taskId = task.path("id");
            if (taskId.isIntegralNumber()) {
                unassignedTaskIds.add(taskId.asLong());
            }
        }
        return resultNode;
    }

    private JsonNode withUnassignedTasks(ObjectNode resultNode, long warehouseId) {
        List<Long> unassignedTaskIds = new ArrayList<>();
        for (JsonNode taskIdNode : resultNode.path("unassignedTaskIds")) {
            unassignedTaskIds.add(taskIdNode.asLong());
        }
        List<TaskResponse> unassignedTasks = unassignedTaskIds.isEmpty() ? List.of() : taskMapper.findDetailsByIds(warehouseId, unassignedTaskIds)
                .stream().map(TaskResponse::from).toList();
        resultNode.set("unassignedTasks", objectMapper.valueToTree(unassignedTasks));
        return resultNode;
    }

    private String generateBatchNo(
            LocalDate businessDate,
            long actorId,
            int routeCount,
            int taskCount,
            OffsetDateTime adoptedAt
    ) {
        return String.format(
                Locale.ROOT,
                "%s%04d%02d%02d%s",
                businessDate.format(DateTimeFormatter.BASIC_ISO_DATE),
                actorId,
                routeCount,
                taskCount,
                BATCH_ADOPTION_TIME.format(adoptedAt)
        );
    }

    public PlanningAdoptResponse adopt(long jobId) {
        PlanningJob job = requireAccessibleJob(jobId);

        DispatchBatch existingBatch = dispatchBatchMapper.findAdoptedByJobId(jobId);
        if (existingBatch != null) return PlanningAdoptResponse.from(existingBatch);

        if (!"succeeded".equals(job.getStatus())) {
            throw new BusinessException(ErrorCode.PLANNING_RESULT_NOT_READY);
        }

        String resultSnapshotJson = planningJobMapper.findResultSnapshot(jobId);
        if (resultSnapshotJson == null) {
            throw new IllegalStateException("Succeeded planning job has no result");
        }

        PlanningInputSnapshot planningInput = objectMapper.readValue(job.getInputSnapshot(), PlanningInputSnapshot.class);
        FixedMatrixPlanningSolver.Result planningResult = objectMapper.readValue(resultSnapshotJson, FixedMatrixPlanningSolver.Result.class);

        if (planningResult.routes().isEmpty()) {
            throw new BusinessException(ErrorCode.PLANNING_NO_ROUTES_TO_ADOPT);
        }
        if (!planningInput.departureAt().toInstant().isAfter(Instant.now())) {
            throw new BusinessException(ErrorCode.PLANNING_DEPARTURE_TIME_INVALID);
        }

        Map<Long, String> mapSnapshots = prepareAdoptionMaps(jobId, planningInput, planningResult);

        return adoptionTransaction.execute(status -> adoptInTransaction(jobId, mapSnapshots));
    }

//    @Transactional(isolation = Isolation.READ_COMMITTED)
    private PlanningAdoptResponse adoptInTransaction(long jobId, Map<Long, String> mapSnapshots) {

        PlanningJob selectedJob = requireAccessibleJob(jobId);
        Long warehouseId = selectedJob.getWarehouseId();

        Warehouse warehouse = warehouseMapper.getWarehouseByIdForUpdate(warehouseId);
        if (warehouse == null) {
            throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
        }

        PlanningJob job = planningJobMapper.findJobByIdForUpdate(jobId);
        if (job == null) {
            throw new BusinessException(ErrorCode.PLANNING_JOB_NOT_FOUND);
        }

        if (!Objects.equals(warehouseId, job.getWarehouseId())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        DispatchBatch existingBatch = dispatchBatchMapper.findAdoptedByJobId(jobId);
        if (existingBatch != null) {
            return PlanningAdoptResponse.from(existingBatch);
        }

        if (!Boolean.TRUE.equals(warehouse.getEnabled())) {
            throw new BusinessException(ErrorCode.WAREHOUSE_DISABLED);
        }

        if (!"succeeded".equals(job.getStatus())) {
            throw new BusinessException(ErrorCode.PLANNING_RESULT_NOT_READY);
        }

        String resultSnapshot = planningJobMapper.findResultSnapshot(jobId);
        if (resultSnapshot == null) {
            throw new IllegalStateException("Succeeded planning job has no result");
        }

        PlanningInputSnapshot input = objectMapper.readValue(job.getInputSnapshot(), PlanningInputSnapshot.class);
        FixedMatrixPlanningSolver.Result result = objectMapper.readValue(resultSnapshot, FixedMatrixPlanningSolver.Result.class);

        if (result.routes().isEmpty()) {
            throw new BusinessException(ErrorCode.PLANNING_NO_ROUTES_TO_ADOPT);
        }

        if (!input.departureAt().toInstant().isAfter(Instant.now())) {
            throw new BusinessException(ErrorCode.PLANNING_DEPARTURE_TIME_INVALID);
        }

        List<Long> taskIds = input.tasks().stream()
                .map(TaskSnapshot::id)
                .toList();

        List<Task> lockedTasks = taskMapper.findByIdsForUpdate(taskIds);
        if (lockedTasks.size() != taskIds.size()) {
            throw new BusinessException(ErrorCode.TASK_NOT_FOUND);
        }

        Map<Long, TaskSnapshot> expectedTasksById = new HashMap<>();
        for (TaskSnapshot task : input.tasks()) {
            expectedTasksById.put(task.id(), task);
        }

        Map<Long, Task> tasksById = new HashMap<>();
        for (Task task : lockedTasks) {
            TaskSnapshot expectedTask = expectedTasksById.get(task.getId());

            if (!Objects.equals(task.getVersion(), expectedTask.version())
                    || !Objects.equals(task.getWarehouseId(), warehouseId)
                    || !Objects.equals(task.getBusinessDate(), input.businessDate())) {
                throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
            }

            if (!"ready".equals(task.getStatus()) || task.getBatchId() != null || task.getRouteId() != null) {
                throw new BusinessException(ErrorCode.PLANNING_TASK_NOT_READY);
            }

            tasksById.put(task.getId(), task);
        }

        if (!Objects.equals(warehouse.getId(), input.warehouse().id())
                || !Objects.equals(warehouse.getVersion(), input.warehouse().version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        List<Long> vehicleIds = input.capacity().stream()
                .map(CapacitySnapshot::vehicleId)
                .toList();

        Map<Long, Vehicle> vehiclesById = new HashMap<>();
        for (Vehicle vehicle : vehicleMapper.findByIdsForUpdate(vehicleIds)) {
            vehiclesById.put(vehicle.getId(), vehicle);
        }

        for (CapacitySnapshot capacity : input.capacity()) {
            Vehicle vehicle = vehiclesById.get(capacity.vehicleId());

            if (vehicle == null
                    || !Objects.equals(vehicle.getWarehouseId(), warehouseId)
                    || !Boolean.TRUE.equals(vehicle.getEnabled())) {
                throw new BusinessException(ErrorCode.PLANNING_VEHICLE_UNAVAILABLE);
            }

            if (!Objects.equals(vehicle.getVersion(), capacity.vehicleVersion())) {
                throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
            }
        }

        List<Long> driverIds = input.capacity().stream()
                .map(CapacitySnapshot::driverId)
                .sorted().toList();

        Map<Long, User> driversById = new HashMap<>();
        for (Long driverId : driverIds) {
            User driver = userMapper.getUserByIdForUpdate(driverId);
            if (driver == null) {
                throw new BusinessException(ErrorCode.PLANNING_DRIVER_UNAVAILABLE);
            }
            driversById.put(driverId, driver);
        }

        for (CapacitySnapshot capacity : input.capacity()) {
            User driver = driversById.get(capacity.driverId());

            if (!Objects.equals(driver.getWarehouseId(), warehouseId)
                    || !Boolean.TRUE.equals(driver.getEnabled())
                    || !"driver".equals(driver.getRole())) {
                throw new BusinessException(ErrorCode.PLANNING_DRIVER_UNAVAILABLE);
            }

            if (!Objects.equals(driver.getVersion(), capacity.driverVersion())) {
                throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
            }
        }

        Set<Long> assignedTaskIds = new HashSet<>();

        for (var route : result.routes()) {
            if (route.stops().isEmpty()) {
                throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
            }

            for (var stop : route.stops()) {
                if (!tasksById.containsKey(stop.taskId()) || !assignedTaskIds.add(stop.taskId())) {
                    throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
                }
            }
        }

        Set<Long> accountedTaskIds = new HashSet<>(assignedTaskIds);

        for (Long taskId : result.unassignedTaskIds()) {
            if (!tasksById.containsKey(taskId) || !accountedTaskIds.add(taskId)) {
                throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
            }
        }

        if (accountedTaskIds.size() != tasksById.size()) {
            throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
        }

        String matrixSnapshot = planningJobMapper.findMatrixSnapshot(jobId);
        if (matrixSnapshot == null) {
            throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
        }

        RoadMatrix matrix = objectMapper.readValue(matrixSnapshot, RoadMatrix.class);

        Set<Long> matrixTaskIds = new HashSet<>(matrix.taskIds());
        if (matrix.warehouseId() != warehouseId
                || matrixTaskIds.size() != matrix.taskIds().size()
                || !matrixTaskIds.equals(expectedTasksById.keySet())) {
            throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
        }

        int nodeCount = matrix.taskIds().size() + 1;
        if (matrix.travelSeconds().length != nodeCount
                || matrix.distanceMeters().length != nodeCount) {
            throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
        }

        for (int node = 0; node < nodeCount; node++) {
            if (matrix.travelSeconds()[node].length != nodeCount
                    || matrix.distanceMeters()[node].length != nodeCount) {
                throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
            }
        }

        Map<Long, Integer> nodeIndexByTaskId = new HashMap<>();
        for (int taskIndex = 0; taskIndex < matrix.taskIds().size(); taskIndex++) {
            nodeIndexByTaskId.put(matrix.taskIds().get(taskIndex), taskIndex + 1);
        }

        // capacityByVehicleId保存提交时选定的[车辆＋司机]组合
        Map<Long, CapacitySnapshot> capacityByVehicleId = new HashMap<>();
        for (CapacitySnapshot capacity : input.capacity()) {
            capacityByVehicleId.put(capacity.vehicleId(), capacity);
        }

        Set<Long> usedVehicleIds = new HashSet<>();     // 两个集合用来防止一辆车或一个司机出现在多条路线
        Set<Long> usedDriverIds = new HashSet<>();

        // 资源时间冲突
        for (var route : result.routes()) {
            CapacitySnapshot capacity = capacityByVehicleId.get(route.vehicleId());

            if (capacity == null
                    || capacity.driverId() != route.driverId()
                    || !usedVehicleIds.add(route.vehicleId())
                    || !usedDriverIds.add(route.driverId())) {
                throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
            }

            BigDecimal totalWeight = BigDecimal.ZERO;
            BigDecimal totalVolume = BigDecimal.ZERO;

            OffsetDateTime availableAt = input.departureAt();
            int fromNode = 0;
            long distanceMeters = 0;

            for (var stop : route.stops()) {
                TaskSnapshot task = expectedTasksById.get(stop.taskId());
                int toNode = nodeIndexByTaskId.get(task.id());

                long travelSeconds = matrix.travelSeconds()[fromNode][toNode];
                long legDistance = matrix.distanceMeters()[fromNode][toNode];
                if (travelSeconds < 0 || legDistance < 0) {
                    throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
                }

                OffsetDateTime arrivalAt = availableAt.plusSeconds(travelSeconds);
                OffsetDateTime serviceStartAt = arrivalAt.isBefore(task.receiveStartAt()) ? task.receiveStartAt() : arrivalAt;
                OffsetDateTime departureAt = serviceStartAt.plusSeconds(task.serviceDurationSeconds());

                if (!arrivalAt.isEqual(stop.arrivalAt())
                        || !serviceStartAt.isEqual(stop.serviceStartAt())
                        || !departureAt.isEqual(stop.departureAt())
                        || departureAt.isAfter(task.receiveEndAt())) {
                    throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
                }

                totalWeight = totalWeight.add(task.weightKg());
                totalVolume = totalVolume.add(task.volumeM3());
                distanceMeters = Math.addExact(distanceMeters, legDistance);
                availableAt = departureAt;
                fromNode = toNode;
            }

            // 返仓复核
            long returnSeconds = matrix.travelSeconds()[fromNode][0];
            long returnDistance = matrix.distanceMeters()[fromNode][0];
            if (returnSeconds < 0 || returnDistance < 0) {
                throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
            }

            OffsetDateTime returnAt = availableAt.plusSeconds(returnSeconds);
            distanceMeters = Math.addExact(distanceMeters, returnDistance);

            if (!returnAt.isEqual(route.returnAt())
                    || returnAt.isAfter(capacity.latestReturnAt())
                    || distanceMeters != route.distanceMeters()) {
                throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
            }

            if (totalWeight.compareTo(capacity.capacityWeightKg()) > 0
                    || totalVolume.compareTo(capacity.capacityVolumeM3()) > 0) {
                throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
            }

            long conflictingRouteCount = routeMapper.countResourceConflicts(
                    route.vehicleId(),
                    route.driverId(),
                    input.departureAt().withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime(),
                    route.returnAt().withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime()
            );

            if (conflictingRouteCount > 0) {
                throw new BusinessException(ErrorCode.PLANNING_RESOURCE_TIME_CONFLICT);
            }
        }

        // 组合批次对象
        LoginUser actor = currentAccount.getLoginUser();
        OffsetDateTime adoptedAt = OffsetDateTime.now(ZoneOffset.UTC);

        if (!input.departureAt().toInstant().isAfter(adoptedAt.toInstant())) {
            throw new BusinessException(ErrorCode.PLANNING_DEPARTURE_TIME_INVALID);
        }

        DispatchBatch batch = new DispatchBatch();
        batch.setBatchNo(generateBatchNo(
                input.businessDate(),
                actor.getId(),
                result.routes().size(),
                assignedTaskIds.size(),
                adoptedAt
        ));
        batch.setWarehouseId(warehouseId);
        batch.setBusinessDate(input.businessDate());
        batch.setPlannedDepartureAt(
                input.departureAt().withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime()
        );
        batch.setRouteCount(result.routes().size());
        batch.setTaskCount(assignedTaskIds.size());
        batch.setStatus("pending_departure");
        batch.setAdoptedBy(actor.getId());
        batch.setAdoptedAt(adoptedAt.toLocalDateTime());
        batch.setVersion(1);
        batch.setWarehouseSnapshot(objectMapper.writeValueAsString(Map.of(      // 保存仓库快照
                "id", warehouse.getId(),
                "name", warehouse.getName(),
                "address", warehouse.getAddress(),
                "longitude", warehouse.getLongitude(),
                "latitude", warehouse.getLatitude(),
                "version", warehouse.getVersion()
        )));

        // 插入批次
        try {
            int insertedRows = dispatchBatchMapper.insert(batch);
            if (insertedRows != 1 || batch.getId() == null) {
                throw new IllegalStateException("Dispatch batch insert failed");
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.PLANNING_BATCH_NUMBER_CONFLICT, e);
        }

        for (var plannedRoute : result.routes()) {
            CapacitySnapshot capacity = capacityByVehicleId.get(plannedRoute.vehicleId());

            Route route = new Route();
            route.setBatchId(batch.getId());
            route.setWarehouseId(warehouseId);
            route.setVehicleId(plannedRoute.vehicleId());
            route.setDriverId(plannedRoute.driverId());
            route.setStatus("assigned");

            route.setPlannedDepartureAt(batch.getPlannedDepartureAt());
            route.setPlannedReturnAt(
                    plannedRoute.returnAt()
                            .withOffsetSameInstant(ZoneOffset.UTC)
                            .toLocalDateTime()
            );
            route.setLatestReturnAt(
                    capacity.latestReturnAt()
                            .withOffsetSameInstant(ZoneOffset.UTC)
                            .toLocalDateTime()
            );
            route.setDistanceM(plannedRoute.distanceMeters());

            // 累计行驶、等待、服务时间和货量
            long travelSeconds = 0;
            long waitingSeconds = 0;
            long serviceSeconds = 0;
            BigDecimal totalWeight = BigDecimal.ZERO;
            BigDecimal totalVolume = BigDecimal.ZERO;
            int fromNode = 0;

            for (var stop : plannedRoute.stops()) {
                TaskSnapshot task = expectedTasksById.get(stop.taskId());
                int toNode = nodeIndexByTaskId.get(task.id());

                travelSeconds = Math.addExact(travelSeconds, matrix.travelSeconds()[fromNode][toNode]);
                waitingSeconds = Math.addExact(
                        waitingSeconds,
                        java.time.Duration.between(stop.arrivalAt(), stop.serviceStartAt()).getSeconds()
                );
                serviceSeconds = Math.addExact(serviceSeconds, task.serviceDurationSeconds());

                totalWeight = totalWeight.add(task.weightKg());
                totalVolume = totalVolume.add(task.volumeM3());
                fromNode = toNode;
            }

            travelSeconds = Math.addExact(travelSeconds, matrix.travelSeconds()[fromNode][0]);

            route.setTravelSeconds(travelSeconds);
            route.setWaitingSeconds(waitingSeconds);
            route.setServiceSeconds(serviceSeconds);
            route.setTotalWeightKg(totalWeight);
            route.setTotalVolumeM3(totalVolume);

            // 保存车辆和司机信息
            Vehicle vehicle = vehiclesById.get(plannedRoute.vehicleId());
            User driver = driversById.get(plannedRoute.driverId());

            route.setResourceSnapshot(objectMapper.writeValueAsString(Map.of(
                    "vehicle", Map.of(
                            "id", vehicle.getId(),
                            "plateNumber", vehicle.getPlateNumber(),
                            "capacityWeightKg", vehicle.getCapacityWeightKg(),
                            "capacityVolumeM3", vehicle.getCapacityVolumeM3(),
                            "version", vehicle.getVersion()
                    ),
                    "driver", Map.of(
                            "id", driver.getId(),
                            "username", driver.getUsername(),
                            "name", driver.getName(),
                            "version", driver.getVersion()
                    )
            )));

            String mapSnapshot = mapSnapshots.get(plannedRoute.vehicleId());
            if (mapSnapshot == null) {
                throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
            }
            route.setMapSnapshot(mapSnapshot);

            if (routeMapper.insert(route) != 1 || route.getId() == null) {
                throw new IllegalStateException("Route insert failed");
            }

            int sequenceNo = 1;

            for (var plannedStop : plannedRoute.stops()) {
                Task task = tasksById.get(plannedStop.taskId());

                RouteStop stop = new RouteStop();
                stop.setRouteId(route.getId());
                stop.setTaskId(task.getId());
                stop.setSequenceNo(sequenceNo++);
                stop.setTaskSnapshot(objectMapper.writeValueAsString(TaskResponse.from(task)));
                stop.setArrivalAt(plannedStop.arrivalAt().withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime());
                stop.setServiceStartAt(plannedStop.serviceStartAt().withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime());
                stop.setDepartureAt(plannedStop.departureAt().withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime());
                stop.setStatus("pending");

                if (routeMapper.insertStop(stop) != 1 || stop.getId() == null) {
                    throw new IllegalStateException("Route stop insert failed");
                }

                int assignedRows = taskMapper.assignToRoute(
                        task.getId(),
                        warehouseId,
                        task.getVersion(),
                        batch.getId(),
                        route.getId(),
                        actor.getId()
                );

                if (assignedRows != 1) {
                    throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
                }
            }
        }

        if (planningJobMapper.markAdopted(jobId, batch.getId()) != 1) {
            throw new IllegalStateException("Planning adoption link update failed");
        }

        if (operationLogMapper.insertBatchAdopt(jobId, batch) != 1) {
            throw new IllegalStateException("Planning adoption log insert failed");
        }

        return PlanningAdoptResponse.from(batch);
    }

    // 准备地图快照
    private Map<Long, String> prepareAdoptionMaps(
            long jobId,
            PlanningInputSnapshot input,
            FixedMatrixPlanningSolver.Result result
    ) {
        Map<Long, MapRoute> savedMapRoutes = new HashMap<>();

        if ("amap_driving".equals(result.source())) {
            JsonNode mapData = getJobMapData(jobId);

            for (JsonNode routeNode : mapData.path("routes")) {
                MapRoute mapRoute = objectMapper.treeToValue(routeNode, MapRoute.class);
                savedMapRoutes.put(mapRoute.vehicleId(), mapRoute);
            }
        }

        Map<Long, String> mapSnapshotsByVehicleId = new HashMap<>();

        for (var route : result.routes()) {
            MapRoute mapRoute;

            if ("amap_driving".equals(result.source())) {
                mapRoute = savedMapRoutes.get(route.vehicleId());
                if (mapRoute == null) {
                    throw new BusinessException(ErrorCode.PLANNING_RESULT_INVALID);
                }
            } else {
                mapRoute = new MapRoute(
                        route.vehicleId(),
                        routeMapPoints(input, route),
                        List.of()
                );
            }

            ObjectNode routeMapNode = objectMapper.valueToTree(mapRoute);
            routeMapNode.put("source", result.source());

            mapSnapshotsByVehicleId.put(route.vehicleId(), objectMapper.writeValueAsString(routeMapNode));
        }

        return mapSnapshotsByVehicleId;
    }
}
