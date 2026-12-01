package com.leeyne.logistics.entity;

import java.time.LocalDateTime;

public class RouteStop {

    private Long id;
    private Long routeId;
    private Long taskId;
    private Integer sequenceNo;
    private String taskSnapshot;

    private LocalDateTime arrivalAt;
    private LocalDateTime serviceStartAt;
    private LocalDateTime departureAt;
    private String status;

    private LocalDateTime simulatedCompletedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getRouteId() {
        return routeId;
    }

    public void setRouteId(Long routeId) {
        this.routeId = routeId;
    }

    public Long getTaskId() {
        return taskId;
    }

    public void setTaskId(Long taskId) {
        this.taskId = taskId;
    }

    public Integer getSequenceNo() {
        return sequenceNo;
    }

    public void setSequenceNo(Integer sequenceNo) {
        this.sequenceNo = sequenceNo;
    }

    public String getTaskSnapshot() {
        return taskSnapshot;
    }

    public void setTaskSnapshot(String taskSnapshot) {
        this.taskSnapshot = taskSnapshot;
    }

    public LocalDateTime getArrivalAt() {
        return arrivalAt;
    }

    public void setArrivalAt(LocalDateTime arrivalAt) {
        this.arrivalAt = arrivalAt;
    }

    public LocalDateTime getServiceStartAt() {
        return serviceStartAt;
    }

    public void setServiceStartAt(LocalDateTime serviceStartAt) {
        this.serviceStartAt = serviceStartAt;
    }

    public LocalDateTime getDepartureAt() {
        return departureAt;
    }

    public void setDepartureAt(LocalDateTime departureAt) {
        this.departureAt = departureAt;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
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