package com.leeyne.logistics.controller;

import com.leeyne.logistics.dto.response.TaskImportConfirmResponse;
import com.leeyne.logistics.dto.response.TaskImportPreviewResponse;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.service.TaskImportService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/tasks/import")
public class TaskImportController {
    private final TaskImportService taskImportService;

    public TaskImportController(TaskImportService taskImportService) {
        this.taskImportService = taskImportService;
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TaskImportPreviewResponse preview(
            @RequestParam("file") MultipartFile file,
            @RequestParam(name = "warehouseId", required = false) Long warehouseId
    ) {
        try (var input = file.getInputStream()) {
            return taskImportService.preview(warehouseId, input);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.TASK_IMPORT_FILE_INVALID, e);
        }
    }

    @PostMapping(value = "/confirm", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<TaskImportConfirmResponse> confirm(
            @RequestParam("file") MultipartFile file,
            @RequestParam(name = "warehouseId", required = false) Long warehouseId
    ) {
        try (var input = file.getInputStream()) {
            TaskImportConfirmResponse importResult = taskImportService.confirm(warehouseId, input);

            if (!importResult.errors().isEmpty()) {
                return ResponseEntity.status(422).body(importResult);
            }

            return ResponseEntity.status(HttpStatus.CREATED).body(importResult);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.TASK_IMPORT_FILE_INVALID, e);
        }
    }

    @GetMapping("/template")
    public ResponseEntity<Resource> downloadTemplate() {
        Resource template = new ClassPathResource("templates/delivery-task-import.csv");

        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("delivery-task-import.csv").build().toString())
                .body(template);
    }
}
