package com.leeyne.logistics.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class Route {

    private Long id;
    private Long batchId;
    private Long warehouseId;
    private Long vehicleId;
    private Long driverId;
    private String status;

    private LocalDateTime plannedDepartureAt;
    private LocalDateTime plannedReturnAt;
    private LocalDateTime latestReturnAt;

    private Long distanceM;
    private Long travelSeconds;
    private Long waitingSeconds;
    private Long serviceSeconds;
    private BigDecimal totalWeightKg;
    private BigDecimal totalVolumeM3;

    private String resourceSnapshot;
    private String mapSnapshot;

    private LocalDateTime simulatedDepartedAt;
    private LocalDateTime simulatedCompletedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getBatchId() {
        return batchId;
    }

    public void setBatchId(Long batchId) {
        this.batchId = batchId;
    }

    public Long getWarehouseId() {
        return warehouseId;
    }

    public void setWarehouseId(Long warehouseId) {
        this.warehouseId = warehouseId;
    }

    public Long getVehicleId() {
        return vehicleId;
    }

    public void setVehicleId(Long vehicleId) {
        this.vehicleId = vehicleId;
    }

    public Long getDriverId() {
        return driverId;
    }

    public void setDriverId(Long driverId) {
        this.driverId = driverId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public LocalDateTime getPlannedDepartureAt() {
        return plannedDepartureAt;
    }

    public void setPlannedDepartureAt(LocalDateTime plannedDepartureAt) {
        this.plannedDepartureAt = plannedDepartureAt;
    }

    public LocalDateTime getPlannedReturnAt() {
        return plannedReturnAt;
    }

    public void setPlannedReturnAt(LocalDateTime plannedReturnAt) {
        this.plannedReturnAt = plannedReturnAt;
    }

    public LocalDateTime getLatestReturnAt() {
        return latestReturnAt;
    }

    public void setLatestReturnAt(LocalDateTime latestReturnAt) {
        this.latestReturnAt = latestReturnAt;
    }

    public Long getDistanceM() {
        return distanceM;
    }

    public void setDistanceM(Long distanceM) {
        this.distanceM = distanceM;
    }

    public Long getTravelSeconds() {
        return travelSeconds;
    }

    public void setTravelSeconds(Long travelSeconds) {
        this.travelSeconds = travelSeconds;
    }

    public Long getWaitingSeconds() {
        return waitingSeconds;
    }

    public void setWaitingSeconds(Long waitingSeconds) {
        this.waitingSeconds = waitingSeconds;
    }

    public Long getServiceSeconds() {
        return serviceSeconds;
    }

    public void setServiceSeconds(Long serviceSeconds) {
        this.serviceSeconds = serviceSeconds;
    }

    public BigDecimal getTotalWeightKg() {
        return totalWeightKg;
    }

    public void setTotalWeightKg(BigDecimal totalWeightKg) {
        this.totalWeightKg = totalWeightKg;
    }

    public BigDecimal getTotalVolumeM3() {
        return totalVolumeM3;
    }

    public void setTotalVolumeM3(BigDecimal totalVolumeM3) {
        this.totalVolumeM3 = totalVolumeM3;
    }

    public String getResourceSnapshot() {
        return resourceSnapshot;
    }

    public void setResourceSnapshot(String resourceSnapshot) {
        this.resourceSnapshot = resourceSnapshot;
    }

    public String getMapSnapshot() {
        return mapSnapshot;
    }

    public void setMapSnapshot(String mapSnapshot) {
        this.mapSnapshot = mapSnapshot;
    }

    public LocalDateTime getSimulatedDepartedAt() {
        return simulatedDepartedAt;
    }

    public void setSimulatedDepartedAt(LocalDateTime simulatedDepartedAt) {
        this.simulatedDepartedAt = simulatedDepartedAt;
    }

    public LocalDateTime getSimulatedCompletedAt() {
        return simulatedCompletedAt;
    }

    public void setSimulatedCompletedAt(LocalDateTime simulatedCompletedAt) {
        this.simulatedCompletedAt = simulatedCompletedAt;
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