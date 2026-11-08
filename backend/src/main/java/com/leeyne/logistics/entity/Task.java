package com.leeyne.logistics.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public class Task {
    private Long id;
    private Long warehouseId;
    private Long storeId;
    private LocalDate businessDate;
    private String externalTaskNo;
    private String sourceType;
    private String storeNameSnapshot;
    private String deliveryAddress;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private BigDecimal weightKg;
    private BigDecimal volumeM3;
    private LocalDateTime receiveWindowStart;
    private LocalDateTime receiveWindowEnd;
    private Integer serviceDurationSeconds;
    private String status;
    private Boolean planningSubmitted;
    private Long batchId;
    private Long routeId;
    private String remark;
    private String cancelReason;
    private String cancelledFromStatus;
    private Long cancelledBy;
    private LocalDateTime cancelledAt;

    private Long createdBy;
    private Long updatedBy;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getWarehouseId() {
        return warehouseId;
    }

    public void setWarehouseId(Long warehouseId) {
        this.warehouseId = warehouseId;
    }

    public Long getStoreId() {
        return storeId;
    }

    public void setStoreId(Long storeId) {
        this.storeId = storeId;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public void setBusinessDate(LocalDate businessDate) {
        this.businessDate = businessDate;
    }

    public String getExternalTaskNo() {
        return externalTaskNo;
    }

    public void setExternalTaskNo(String externalTaskNo) {
        this.externalTaskNo = externalTaskNo;
    }

    public String getSourceType() {
        return sourceType;
    }

    public void setSourceType(String sourceType) {
        this.sourceType = sourceType;
    }

    public String getStoreNameSnapshot() {
        return storeNameSnapshot;
    }

    public void setStoreNameSnapshot(String storeNameSnapshot) {
        this.storeNameSnapshot = storeNameSnapshot;
    }

    public String getDeliveryAddress() {
        return deliveryAddress;
    }

    public void setDeliveryAddress(String deliveryAddress) {
        this.deliveryAddress = deliveryAddress;
    }

    public BigDecimal getLongitude() {
        return longitude;
    }

    public void setLongitude(BigDecimal longitude) {
        this.longitude = longitude;
    }

    public BigDecimal getLatitude() {
        return latitude;
    }

    public void setLatitude(BigDecimal latitude) {
        this.latitude = latitude;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public void setWeightKg(BigDecimal weightKg) {
        this.weightKg = weightKg;
    }

    public BigDecimal getVolumeM3() {
        return volumeM3;
    }

    public void setVolumeM3(BigDecimal volumeM3) {
        this.volumeM3 = volumeM3;
    }

    public LocalDateTime getReceiveWindowStart() {
        return receiveWindowStart;
    }

    public void setReceiveWindowStart(LocalDateTime receiveWindowStart) {
        this.receiveWindowStart = receiveWindowStart;
    }

    public LocalDateTime getReceiveWindowEnd() {
        return receiveWindowEnd;
    }

    public void setReceiveWindowEnd(LocalDateTime receiveWindowEnd) {
        this.receiveWindowEnd = receiveWindowEnd;
    }

    public Integer getServiceDurationSeconds() {
        return serviceDurationSeconds;
    }

    public void setServiceDurationSeconds(Integer serviceDurationSeconds) {
        this.serviceDurationSeconds = serviceDurationSeconds;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Boolean getPlanningSubmitted() {
        return planningSubmitted;
    }

    public void setPlanningSubmitted(Boolean planningSubmitted) {
        this.planningSubmitted = planningSubmitted;
    }

    public Long getBatchId() {
        return batchId;
    }

    public void setBatchId(Long batchId) {
        this.batchId = batchId;
    }

    public Long getRouteId() {
        return routeId;
    }

    public void setRouteId(Long routeId) {
        this.routeId = routeId;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public void setCancelReason(String cancelReason) {
        this.cancelReason = cancelReason;
    }

    public String getCancelledFromStatus() {
        return cancelledFromStatus;
    }

    public void setCancelledFromStatus(String cancelledFromStatus) {
        this.cancelledFromStatus = cancelledFromStatus;
    }

    public Long getCancelledBy() {
        return cancelledBy;
    }

    public void setCancelledBy(Long cancelledBy) {
        this.cancelledBy = cancelledBy;
    }

    public LocalDateTime getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(LocalDateTime cancelledAt) {
        this.cancelledAt = cancelledAt;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Long createdBy) {
        this.createdBy = createdBy;
    }

    public Long getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(Long updatedBy) {
        this.updatedBy = updatedBy;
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
