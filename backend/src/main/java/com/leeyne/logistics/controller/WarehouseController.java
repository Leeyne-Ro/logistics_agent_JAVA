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
        Warehouse warehouse = warehouseService.getWarehouseById(id);
        return WarehouseResponse.from(warehouse);
    }


    @Operation(summary = "新增仓库")
    @PostMapping("/warehouses")
    @ResponseStatus(HttpStatus.CREATED)
    public WarehouseResponse createWarehouse(
            @Parameter(description = "", example = "")
            @Valid @RequestBody WarehouseCreateRequest request
    ){
        Warehouse warehouse = warehouseService.createWarehouse(request);
        return WarehouseResponse.from(warehouse);
    }

    @Operation(summary = "分页")
    @GetMapping("/warehouses")
    public PageResponse<WarehouseResponse> getWarehousePage(
            @RequestParam(name = "name", required = false) String name,
            @RequestParam(name = "enable", required = false) Boolean enable,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "15") int size
    ) {
        return warehouseService.getWarehousePage(name, enable, page, size);
    }

    @Operation(summary = "修改仓库信息")
    @PutMapping("/warehouses/{id}")
    public WarehouseResponse updateWarehouse(
            @PathVariable("id") Long id,
            @Valid @RequestBody WarehouseUpdateRequest request
    ) {
        Warehouse warehouse = warehouseService.updateWarehouseInfo(id, request);
        return WarehouseResponse.from(warehouse);
    }




}
