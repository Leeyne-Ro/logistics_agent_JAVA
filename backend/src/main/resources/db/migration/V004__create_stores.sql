CREATE TABLE stores (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '门店ID',
    name VARCHAR(100) NOT NULL COMMENT '门店名称',
    address VARCHAR(255) NOT NULL COMMENT '门店地址',
    longitude DECIMAL(10,7) NOT NULL COMMENT '经度，GCJ-02',
    latitude DECIMAL(10,7) NOT NULL COMMENT '纬度，GCJ-02',
    default_receive_start TIME DEFAULT NULL COMMENT '默认收货开始时刻',
    default_receive_end TIME DEFAULT NULL COMMENT '默认收货结束时刻',
    default_service_duration_seconds INT DEFAULT NULL COMMENT '默认服务时长，秒',
    enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1启用，0停用',
    remark VARCHAR(200) DEFAULT NULL COMMENT '备注',
    version INT NOT NULL DEFAULT 1 COMMENT '版本号',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_stores_location (address, longitude, latitude),

    CONSTRAINT chk_stores_longitude
        CHECK (longitude BETWEEN -180 AND 180),
    CONSTRAINT chk_stores_latitude
        CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT chk_stores_enabled
        CHECK (enabled IN (0, 1)),
    CONSTRAINT chk_stores_version
        CHECK (version >= 1),
    CONSTRAINT chk_stores_receive_window
        CHECK (
            (default_receive_start IS NULL AND default_receive_end IS NULL)
                OR (
                default_receive_start IS NOT NULL
                    AND default_receive_end IS NOT NULL
                    AND default_receive_start >= '00:00:00'
                    AND default_receive_end <= '23:59:59'
                    AND default_receive_start < default_receive_end
                )
            ),

    CONSTRAINT chk_stores_service_duration
        CHECK (
            default_service_duration_seconds IS NULL
                OR default_service_duration_seconds BETWEEN 0 AND 86399
            ),

    CONSTRAINT chk_stores_service_fits_window
        CHECK (
            default_service_duration_seconds IS NULL
                OR default_receive_start IS NULL
                OR default_service_duration_seconds <= TIME_TO_SEC(default_receive_end) - TIME_TO_SEC(default_receive_start)
            )
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='全局门店表';
