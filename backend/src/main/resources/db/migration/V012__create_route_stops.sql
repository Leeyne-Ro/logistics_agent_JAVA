CREATE TABLE route_stops (
    id BIGINT NOT NULL AUTO_INCREMENT,
    route_id BIGINT NOT NULL,
    task_id BIGINT NOT NULL,
    sequence_no INT NOT NULL COMMENT '停靠顺序，从1开始',

    task_snapshot JSON NOT NULL COMMENT '任务编号、门店、地址、坐标及配送要求',

    arrival_at DATETIME(6) NOT NULL COMMENT '预计到达时间，UTC',
    service_start_at DATETIME(6) NOT NULL COMMENT '预计开始服务时间，UTC',
    departure_at DATETIME(6) NOT NULL COMMENT '预计离开时间，UTC',

    status VARCHAR(16) NOT NULL DEFAULT 'pending',
    simulated_completed_at DATETIME(6) DEFAULT NULL,

    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uk_route_stops_sequence (route_id, sequence_no),
    UNIQUE KEY uk_route_stops_task (route_id, task_id),
    KEY idx_route_stops_task (task_id),

    CONSTRAINT chk_route_stops_sequence
     CHECK (sequence_no >= 1),
    CONSTRAINT chk_route_stops_status
     CHECK (status IN ('pending', 'completed')),
    CONSTRAINT chk_route_stops_times CHECK (
     arrival_at <= service_start_at
         AND service_start_at <= departure_at
     )
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='配送路线的任务停靠点';