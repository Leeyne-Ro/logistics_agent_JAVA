CREATE TABLE routes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    batch_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    vehicle_id BIGINT NOT NULL,
    driver_id BIGINT NOT NULL,

    status VARCHAR(24) NOT NULL DEFAULT 'assigned',

    planned_departure_at DATETIME(6) NOT NULL COMMENT '计划出发时间，UTC',
    planned_return_at DATETIME(6) NOT NULL COMMENT '计划返仓时间，UTC',
    latest_return_at DATETIME(6) NOT NULL COMMENT '最晚返仓上界，UTC',

    distance_m BIGINT NOT NULL,
    travel_seconds BIGINT NOT NULL,
    waiting_seconds BIGINT NOT NULL,
    service_seconds BIGINT NOT NULL,
    total_weight_kg DECIMAL(10,3) NOT NULL,
    total_volume_m3 DECIMAL(10,6) NOT NULL,

    resource_snapshot JSON NOT NULL COMMENT '车牌、司机姓名、容量及版本',
    map_snapshot JSON NOT NULL COMMENT '仓库、停靠点及道路折线',

    simulated_departed_at DATETIME(6) DEFAULT NULL,
    simulated_completed_at DATETIME(6) DEFAULT NULL,

    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uk_routes_batch_vehicle (batch_id, vehicle_id),
    UNIQUE KEY uk_routes_batch_driver (batch_id, driver_id),
    KEY idx_routes_vehicle_departure (vehicle_id, planned_departure_at),
    KEY idx_routes_driver_departure (driver_id, planned_departure_at),
    KEY idx_routes_status_departure (status, planned_departure_at),

    CONSTRAINT chk_routes_status
        CHECK (status IN ('assigned', 'delivering', 'completed')),
    CONSTRAINT chk_routes_times CHECK (
        planned_departure_at <= planned_return_at
            AND planned_return_at <= latest_return_at
        ),
    CONSTRAINT chk_routes_metrics CHECK (
        distance_m >= 0
            AND travel_seconds >= 0
            AND waiting_seconds >= 0
            AND service_seconds >= 0
            AND total_weight_kg > 0
            AND total_volume_m3 > 0
        )
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='配送批次中的车辆路线';