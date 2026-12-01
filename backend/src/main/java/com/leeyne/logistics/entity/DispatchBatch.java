package com.leeyne.logistics.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

public class DispatchBatch {
    private Long id;
    private String batchNo;
    private Long warehouseId;
    private LocalDate businessDate;
    private LocalDateTime plannedDepartureAt;
    private String warehouseSnapshot;

    private Integer routeCount;
    private Integer taskCount;
    private String status;

    private Long adoptedBy;
    private LocalDateTime adoptedAt;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String warehouseName;
    private String adoptedByName;

    public String getWarehouseName() {
        return warehouseName;
    }

    public void setWarehouseName(String warehouseName) {
        this.warehouseName = warehouseName;
    }

    public String getAdoptedByName() {
        return adoptedByName;
    }

    public void setAdoptedByName(String adoptedByName) {
        this.adoptedByName = adoptedByName;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public void setBatchNo(String batchNo) {
        this.batchNo = batchNo;
    }

    public Long getWarehouseId() {
        return warehouseId;
    }

    public void setWarehouseId(Long warehouseId) {
        this.warehouseId = warehouseId;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public void setBusinessDate(LocalDate businessDate) {
        this.businessDate = businessDate;
    }

    public LocalDateTime getPlannedDepartureAt() {
        return plannedDepartureAt;
    }

    public void setPlannedDepartureAt(LocalDateTime plannedDepartureAt) {
        this.plannedDepartureAt = plannedDepartureAt;
    }

    public String getWarehouseSnapshot() {
        return warehouseSnapshot;
    }

    public void setWarehouseSnapshot(String warehouseSnapshot) {
        this.warehouseSnapshot = warehouseSnapshot;
    }

    public Integer getRouteCount() {
        return routeCount;
    }

    public void setRouteCount(Integer routeCount) {
        this.routeCount = routeCount;
    }

    public Integer getTaskCount() {
        return taskCount;
    }

    public void setTaskCount(Integer taskCount) {
        this.taskCount = taskCount;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getAdoptedBy() {
        return adoptedBy;
    }

    public void setAdoptedBy(Long adoptedBy) {
        this.adoptedBy = adoptedBy;
    }

    public LocalDateTime getAdoptedAt() {
        return adoptedAt;
    }

    public void setAdoptedAt(LocalDateTime adoptedAt) {
        this.adoptedAt = adoptedAt;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
