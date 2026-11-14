package com.leeyne.logistics.controller;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.request.store.StoreCreateRequest;
import com.leeyne.logistics.dto.request.store.StoreStatusUpdateRequest;
import com.leeyne.logistics.dto.request.store.StoreUpdateRequest;
import com.leeyne.logistics.dto.response.StoreResponse;
import com.leeyne.logistics.service.StoreService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@Tag(name = "门店管理")
@RestController
public class StoreController {
    public final StoreService storeService;

    public StoreController(StoreService storeService) {
        this.storeService = storeService;
    }

    @Operation(summary = "查询门店详情")
    @GetMapping("/stores/{id}")
    public StoreResponse getStoreById(@PathVariable("id") Long id) {
        return StoreResponse.from(storeService.getStoreById(id));
    }

    @Operation(summary = "新增门店")
    @PostMapping("/stores")
    @ResponseStatus(HttpStatus.CREATED)
    public StoreResponse createStore(@Valid @RequestBody StoreCreateRequest request) {
        return StoreResponse.from(storeService.createStore(request));
    }

    @Operation(summary = "分页查询门店")
    @GetMapping("/stores")
    public PageResponse<StoreResponse> getStorePage(
            @RequestParam(name = "name", required = false) String name,
            @RequestParam(name = "enabled", required = false) Boolean enabled,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "15") int size
    ) {
        return storeService.getStorePage(name, enabled, page, size);
    }

    @Operation(summary = "修改门店信息")
    @PutMapping("/stores/{id}")
    public StoreResponse updateStore(@PathVariable("id") Long id, @Valid @RequestBody StoreUpdateRequest request) {
        return StoreResponse.from(storeService.updateStore(id, request));
    }

    @Operation(summary = "启用或停用门店")
    @PatchMapping("/stores/{id}/status")
    public StoreResponse updateStoreStatus(@PathVariable("id") Long id, @Valid @RequestBody StoreStatusUpdateRequest request) {
        return StoreResponse.from(storeService.updateStoreStatus(id, request));
    }

}
