CREATE TABLE warehouses (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT 'ID',
    name VARCHAR(100) NOT NULL,
    address VARCHAR(255) NOT NULL,
    longitude DECIMAL(10,7) NOT NULL COMMENT 'GCJ-02',
    latitude DECIMAL(10,7) NOT NULL COMMENT 'GCJ-02',
    enabled TINYINT NOT NULL DEFAULT 0 COMMENT '10',
    remark VARCHAR(500) DEFAULT NULL,
    version INT NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP,

    PRIMARY KEY (id),

    UNIQUE KEY uk_warehouses_location (
        address, longitude, latitude
    ),

    CONSTRAINT chk_warehouses_enabled
        CHECK (enabled IN (0, 1)),

    CONSTRAINT chk_warehouses_latitude
        CHECK (latitude BETWEEN -90 AND 90),

    CONSTRAINT chk_warehouses_longitude
        CHECK (longitude BETWEEN -180 AND 180),

    CONSTRAINT chk_warehouses_version
        CHECK (version >= 1)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci;
