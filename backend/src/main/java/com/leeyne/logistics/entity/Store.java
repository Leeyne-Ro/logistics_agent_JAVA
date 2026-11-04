package com.leeyne.logistics.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;

public class Store {
    private Long id;
    private String name;
    private String address;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private LocalTime defaultReceiveStart;
    private LocalTime defaultReceiveEnd;
    private Integer defaultServiceDurationSeconds;
    private Boolean enabled;
    private String remark;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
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

    public LocalTime getDefaultReceiveStart() {
        return defaultReceiveStart;
    }

    public void setDefaultReceiveStart(LocalTime defaultReceiveStart) {
        this.defaultReceiveStart = defaultReceiveStart;
    }

    public LocalTime getDefaultReceiveEnd() {
        return defaultReceiveEnd;
    }

    public void setDefaultReceiveEnd(LocalTime defaultReceiveEnd) {
        this.defaultReceiveEnd = defaultReceiveEnd;
    }

    public Integer getDefaultServiceDurationSeconds() {
        return defaultServiceDurationSeconds;
    }

    public void setDefaultServiceDurationSeconds(Integer defaultServiceDurationSeconds) {
        this.defaultServiceDurationSeconds = defaultServiceDurationSeconds;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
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
