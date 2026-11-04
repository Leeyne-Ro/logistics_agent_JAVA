package com.leeyne.logistics.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.leeyne.logistics.dto.PageResponse;
import com.leeyne.logistics.dto.WarehouseCreateRequest;
import com.leeyne.logistics.dto.WarehouseUpdateRequest;
import com.leeyne.logistics.dto.WarehouseStatusUpdateRequest;
import com.leeyne.logistics.entity.Warehouse;
import com.leeyne.logistics.service.WarehouseService;
import com.leeyne.logistics.dto.WarehouseResponse;

@RestController
@RequestMapping()
@Tag(name = "仓库管理", description = "仓库查询、新增、修改及启停")
public class WarehouseController {

    private final WarehouseService warehouseService;

    public WarehouseController(WarehouseService warehouseService) {
        this.warehouseService = warehouseService;
    }


    @Operation(summary = "查询仓库信息")
    @GetMapping("/warehouses/{id}")
    public WarehouseResponse getWarehouseById(@PathVariable("id") Long id){
        return WarehouseResponse.from(warehouseService.getWarehouseById(id));
    }


    @Operation(summary = "新增仓库")
    @PostMapping("/warehouses")
    @ResponseStatus(HttpStatus.CREATED)
    public WarehouseResponse createWarehouse(
            @Parameter(description = "", example = "")
            @Valid @RequestBody WarehouseCreateRequest request
    ){
        return WarehouseResponse.from(warehouseService.createWarehouse(request));
    }

    @Operation(summary = "分页")
    @GetMapping("/warehouses")
    public PageResponse<WarehouseResponse> getWarehousePage(
            @RequestParam(name = "name", required = false) String name,
            @RequestParam(name = "enabled", required = false) Boolean enabled,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "15") int size
    ) {
        return warehouseService.getWarehousePage(name, enabled, page, size);
    }

    @Operation(summary = "修改仓库信息")
    @PutMapping("/warehouses/{id}")
    public WarehouseResponse updateWarehouse(
            @PathVariable("id") Long id,
            @Valid @RequestBody WarehouseUpdateRequest request
    ) {
        return WarehouseResponse.from(warehouseService.updateWarehouseInfo(id, request));
    }





    @Operation(summary = "启用或停用仓库")
    @PatchMapping("/warehouses/{id}/status")
    public WarehouseResponse updateWarehouseStatus(
            @PathVariable("id") Long id,
            @Valid @RequestBody WarehouseStatusUpdateRequest request) {
        Warehouse warehouse = warehouseService.updateWarehouseStatus(id, request);
        return WarehouseResponse.from(warehouse);
    }
}
