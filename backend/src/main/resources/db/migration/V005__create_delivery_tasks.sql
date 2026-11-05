CREATE TABLE delivery_tasks (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '任务ID',
    warehouse_id BIGINT NOT NULL COMMENT '发出仓库ID',
    store_id BIGINT NOT NULL COMMENT '收货门店ID',
    business_date DATE NOT NULL COMMENT '上海时区配送日期',

    external_task_no VARCHAR(64) COLLATE utf8mb4_bin DEFAULT NULL COMMENT '外部任务编号，CSV必填',
    source_type VARCHAR(16) NOT NULL DEFAULT 'manual' COMMENT 'manual或csv',

    store_name_snapshot VARCHAR(100) NOT NULL COMMENT '门店名称快照',
    delivery_address VARCHAR(255) NOT NULL COMMENT '本次配送地址',
    longitude DECIMAL(10,7) NOT NULL COMMENT '经度，GCJ-02',
    latitude DECIMAL(10,7) NOT NULL COMMENT '纬度，GCJ-02',
    weight_kg DECIMAL(10,3) NOT NULL COMMENT '重量，kg',
    volume_m3 DECIMAL(10,6) NOT NULL COMMENT '体积，立方米',
    receive_window_start DATETIME(6) NOT NULL COMMENT '收货开始，UTC',
    receive_window_end DATETIME(6) NOT NULL COMMENT '收货结束，UTC',
    service_duration_seconds INT NOT NULL COMMENT '服务时长，秒',

    status VARCHAR(24) NOT NULL DEFAULT 'pending_ready',
    planning_submitted TINYINT NOT NULL DEFAULT 0 COMMENT '是否曾成功提交规划',
    batch_id BIGINT DEFAULT NULL COMMENT '已采用批次ID',
    route_id BIGINT DEFAULT NULL COMMENT '已采用路线ID',
    remark VARCHAR(200) DEFAULT NULL,
    cancel_reason VARCHAR(200) DEFAULT NULL,
    cancelled_from_status VARCHAR(24) DEFAULT NULL,
    cancelled_by BIGINT DEFAULT NULL COMMENT '取消操作用户ID',
    cancelled_at DATETIME(6) DEFAULT NULL,

    created_by BIGINT NOT NULL COMMENT '创建用户ID',
    updated_by BIGINT NOT NULL COMMENT '最近修改用户ID',
    version INT NOT NULL DEFAULT 1,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uk_tasks_warehouse_external (warehouse_id, external_task_no),
    KEY idx_tasks_warehouse_date_status (warehouse_id, business_date, status, id),
    KEY idx_tasks_store_status (store_id, status),
    KEY idx_tasks_batch (batch_id),
    KEY idx_tasks_route (route_id),
    CONSTRAINT chk_tasks_source
        CHECK (source_type IN ('manual', 'csv')),
    CONSTRAINT chk_tasks_csv_number
        CHECK (
            source_type != 'csv'
            OR (external_task_no IS NOT NULL AND CHAR_LENGTH(TRIM(external_task_no)) > 0)
        ),
    CONSTRAINT chk_tasks_longitude
        CHECK (longitude BETWEEN -180 AND 180),
    CONSTRAINT chk_tasks_latitude
        CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT chk_tasks_weight
        CHECK (weight_kg > 0),
    CONSTRAINT chk_tasks_volume
        CHECK (volume_m3 > 0),
    CONSTRAINT chk_tasks_window
        CHECK (receive_window_start < receive_window_end),
    CONSTRAINT chk_tasks_service
        CHECK (
            service_duration_seconds BETWEEN 0 AND 86399
            AND service_duration_seconds <= TIMESTAMPDIFF(SECOND, receive_window_start, receive_window_end)
        ),
    CONSTRAINT chk_tasks_status
        CHECK (status IN ('pending_ready', 'ready', 'assigned', 'delivering', 'completed', 'cancelled')),
    CONSTRAINT chk_tasks_planning_submitted
        CHECK (planning_submitted IN (0, 1)),
    CONSTRAINT chk_tasks_version
        CHECK (version >= 1)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='配送任务';