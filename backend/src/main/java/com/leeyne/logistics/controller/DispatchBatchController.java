package com.leeyne.logistics.controller;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.response.DispatchBatchResponse;
import com.leeyne.logistics.service.DispatchBatchService;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;

@RestController
@RequestMapping("/dispatch-batches")
public class DispatchBatchController {

    private final DispatchBatchService dispatchBatchService;

    public DispatchBatchController(DispatchBatchService dispatchBatchService) {
        this.dispatchBatchService = dispatchBatchService;
    }

    @GetMapping
    public PageResponse<DispatchBatchResponse> getBatchPage(
            @RequestParam(name = "warehouseId", required = false) Long warehouseId,
            @RequestParam(name = "businessDate", required = false) LocalDate businessDate,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "15") int size
    ) {
        return dispatchBatchService.getBatchPage(warehouseId, businessDate, status, page, size);
    }

    @GetMapping("/{batchId}")
    public JsonNode getBatchDetail(@PathVariable("batchId") long batchId) {
        return dispatchBatchService.getBatchDetail(batchId);
    }

    @GetMapping("/{batchId}/map-data")
    public JsonNode getBatchMapData(@PathVariable("batchId") long batchId) {
        return dispatchBatchService.getBatchMapData(batchId);
    }
}