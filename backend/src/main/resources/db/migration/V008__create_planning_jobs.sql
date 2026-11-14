CREATE TABLE planning_jobs (
   id BIGINT NOT NULL AUTO_INCREMENT,
   warehouse_id BIGINT NOT NULL,
   business_date DATE NOT NULL,
   requested_by BIGINT NOT NULL,

   request_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
   request_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
   task_count INT NOT NULL,
   planned_departure_at DATETIME(6) NOT NULL,
   input_snapshot JSON NOT NULL,
   matrix_snapshot JSON DEFAULT NULL,
   solver_options JSON NOT NULL,

   status VARCHAR(24) NOT NULL DEFAULT 'queued',
   stage VARCHAR(32) DEFAULT NULL,
   stop_reason VARCHAR(64) DEFAULT NULL,
   error_message TEXT,
   execution_token VARCHAR(64) DEFAULT NULL,
   lease_expires_at DATETIME(6) DEFAULT NULL,

   started_at DATETIME(6) DEFAULT NULL,
   finished_at DATETIME(6) DEFAULT NULL,
   created_at DATETIME(6) NOT NULL,
   updated_at DATETIME(6) NOT NULL,

   PRIMARY KEY (id),
   UNIQUE KEY uk_planning_jobs_warehouse_request (warehouse_id, request_key),
   KEY idx_planning_jobs_warehouse_created (warehouse_id, created_at, id),
   KEY idx_planning_jobs_status_created (status, created_at, id),

   CONSTRAINT chk_planning_jobs_task_count CHECK (task_count > 0),
   CONSTRAINT chk_planning_jobs_status
       CHECK (status IN ('queued', 'running', 'succeeded', 'failed'))
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='异步配送规划作业';