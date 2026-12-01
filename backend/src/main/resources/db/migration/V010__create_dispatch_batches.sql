CREATE TABLE dispatch_batches (
    id BIGINT NOT NULL AUTO_INCREMENT,
    batch_no VARCHAR(64) COLLATE ascii_bin NOT NULL COMMENT '批次业务编号',

    warehouse_id BIGINT NOT NULL,
    business_date DATE NOT NULL COMMENT '配送日期',
    planned_departure_at DATETIME(6) NOT NULL COMMENT '计划出发时间，UTC',
    warehouse_snapshot JSON NOT NULL COMMENT '采用时的仓库信息',

    route_count INT NOT NULL COMMENT '实际采用的路线数量',
    task_count INT NOT NULL COMMENT '实际安排的任务数量',
    status VARCHAR(24) NOT NULL DEFAULT 'pending_departure',

    adopted_by BIGINT NOT NULL COMMENT '操作人ID',
    adopted_at DATETIME(6) NOT NULL COMMENT '采用时间，UTC',
    version INT NOT NULL DEFAULT 1,

    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uk_dispatch_batches_no (batch_no),
    KEY idx_dispatch_batches_warehouse_date_status (warehouse_id, business_date, status),

    CONSTRAINT chk_dispatch_batches_counts
      CHECK (route_count > 0 AND task_count >= route_count),
    CONSTRAINT chk_dispatch_batches_status
      CHECK (status IN ('pending_departure', 'delivering', 'completed')),
    CONSTRAINT chk_dispatch_batches_version
      CHECK (version >= 1)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='已采用的配送批次';

ALTER TABLE planning_job_results
    ADD COLUMN adopted_batch_id BIGINT DEFAULT NULL COMMENT '采用后生成的批次ID',
    ADD UNIQUE KEY uk_planning_results_adopted_batch (adopted_batch_id);