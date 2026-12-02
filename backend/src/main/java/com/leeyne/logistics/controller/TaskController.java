package com.leeyne.logistics.controller;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.request.task.TaskCancelRequest;
import com.leeyne.logistics.dto.request.task.TaskCreateRequest;
import com.leeyne.logistics.dto.request.task.TaskReadyRequest;
import com.leeyne.logistics.dto.request.task.TaskUpdateRequest;
import com.leeyne.logistics.dto.response.StoreResponse;
import com.leeyne.logistics.dto.response.TaskResponse;
import com.leeyne.logistics.dto.response.TaskStoreOption;
import com.leeyne.logistics.service.StoreService;
import com.leeyne.logistics.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@Tag(name = "任务管理")
@RestController
public class TaskController {
    private final TaskService taskService;
    private final StoreService storeService;

    public TaskController(TaskService taskService, StoreService storeService) {
        this.taskService = taskService;
        this.storeService = storeService;
    }

    @Operation(summary = "查询可用于配送任务的启用门店")
    @GetMapping("/tasks/store-options")
    public PageResponse<TaskStoreOption> getStoreOptions(
            @RequestParam(name = "name", required = false) String name,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "15") int size
    ) {
        PageResponse<StoreResponse> storePage = storeService.getStorePage(name, true, page, size);
        return new PageResponse<>(
                storePage.records().stream().map(TaskStoreOption::from).toList(),
                storePage.total(), storePage.page(), storePage.size(), storePage.totalPages()
        );
    }

    @Operation(summary = "创建任务")
    @PostMapping("/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse createTask(@Valid @RequestBody TaskCreateRequest request) {
        return TaskResponse.from(taskService.createTask(request));
    }

    @Operation(summary = "查看任务信息")
    @GetMapping("/tasks/{id}")
    public TaskResponse getTaskDetail(@PathVariable("id") Long id) {
        return TaskResponse.from(taskService.getTask(id));
    }

    @Operation(summary = "分页查询任务")
    @GetMapping("/tasks")
    public PageResponse<TaskResponse> getTaskPage(
            @RequestParam(name = "warehouseId", required = false) Long warehouseId,
            @RequestParam(name = "businessDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "15") int size
    ) {
        return taskService.getTaskPage(warehouseId, businessDate, status, page, size);
    }

    @Operation(summary = "修改配送任务")
    @PutMapping("/tasks/{id}")
    public TaskResponse updateTask(@PathVariable("id") Long id, @Valid @RequestBody TaskUpdateRequest request) {
        return TaskResponse.from(taskService.updateTask(id, request));
    }

    @Operation(summary = "确认任务备齐")
    @PatchMapping("/tasks/{id}/ready")
    public TaskResponse markReady(@PathVariable("id") Long id, @Valid @RequestBody TaskReadyRequest request) {
        return TaskResponse.from(taskService.markReady(id, request));
    }

    @Operation(summary = "取消任务")
    @PatchMapping("/tasks/{id}/cancel")
    public TaskResponse cancelTask(@PathVariable("id") Long id, @Valid @RequestBody TaskCancelRequest request) {
        return TaskResponse.from(taskService.cancelTask(id, request));
    }

    @Operation(summary = "删除任务")
    @DeleteMapping("/tasks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTask(@PathVariable("id") Long id, @RequestParam("version") Integer version) {
        taskService.deleteTask(id, version);
    }



}
