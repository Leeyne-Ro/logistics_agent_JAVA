package com.leeyne.logistics.controller;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.request.vehicle.VehicleCreateRequest;
import com.leeyne.logistics.dto.request.vehicle.VehicleStatusUpdateRequest;
import com.leeyne.logistics.dto.request.vehicle.VehicleUpdateRequest;
import com.leeyne.logistics.dto.response.VehicleResponse;
import com.leeyne.logistics.service.VehicleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@Tag(name = "车辆管理")
@RestController
public class VehicleController {
    private final VehicleService vehicleService;

    public VehicleController(VehicleService vehicleService) {
        this.vehicleService = vehicleService;
    }

    @Operation(summary = "查询车辆信息")
    @GetMapping("/vehicles/{id}")
    public VehicleResponse getVehicleDetailById(@PathVariable("id") Long id) {
        return VehicleResponse.from(vehicleService.getVehicleDetailById(id));
    }

    @Operation(summary = "新增车辆")
    @PostMapping("/vehicles")
    @ResponseStatus(HttpStatus.CREATED)
    public VehicleResponse createVehicle(@Valid @RequestBody VehicleCreateRequest request) {
        return VehicleResponse.from(vehicleService.createVehicle(request));
    }

    @Operation(summary = "分页查询车辆")
    @GetMapping("/vehicles")
    public PageResponse<VehicleResponse> getVehiclePage(
            @RequestParam(name = "plateNumber", required = false) String plateNumber,
            @RequestParam(name = "warehouseId", required = false) Long warehouseId,
            @RequestParam(name = "enabled", required = false) Boolean enabled,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "15") int size
    ) {
        return vehicleService.getVehiclePage(plateNumber, warehouseId, enabled, page, size);
    }

    @Operation(summary = "修改车辆信息")
    @PutMapping("/vehicles/{id}")
    public VehicleResponse updateVehicle(@PathVariable Long id, @Valid @RequestBody VehicleUpdateRequest request) {
        return VehicleResponse.from(vehicleService.updateVehicle(id, request));
    }

    @Operation(summary = "启用或停用车辆")
    @PatchMapping("/vehicles/{id}/status")
    public VehicleResponse updateVehicleStatus(@PathVariable("id") Long id, @Valid @RequestBody VehicleStatusUpdateRequest request) {
        return VehicleResponse.from(vehicleService.updateVehicleStatus(id, request));
    }


}
