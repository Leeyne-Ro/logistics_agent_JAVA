CREATE TABLE vehicles (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '车辆ID',
    plate_number VARCHAR(10) COLLATE utf8mb4_bin NOT NULL COMMENT '车牌号',
    warehouse_id BIGINT NOT NULL COMMENT '所属仓库ID',
    capacity_weight_kg DECIMAL(10,3) NOT NULL COMMENT '最大载重，kg',
    capacity_volume_m3 DECIMAL(10,6) NOT NULL COMMENT '最大容积，立方米',
    enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1启用，0停用',
    remark VARCHAR(200) DEFAULT NULL COMMENT '备注',
    version INT NOT NULL DEFAULT 1 COMMENT '版本号',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_vehicles_plate_number (plate_number),
    KEY idx_vehicles_warehouse_enabled (warehouse_id, enabled),

    CONSTRAINT chk_vehicles_capacity_weight
      CHECK (capacity_weight_kg > 0),
    CONSTRAINT chk_vehicles_capacity_volume
      CHECK (capacity_volume_m3 > 0),
    CONSTRAINT chk_vehicles_enabled
      CHECK (enabled IN (0, 1)),
    CONSTRAINT chk_vehicles_version
      CHECK (version >= 1)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='车辆表';