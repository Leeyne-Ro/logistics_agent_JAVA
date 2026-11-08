/**
    删除任务时，`action` 写 task_delete，`entity_type` 写 delivery_task，`entity_id` 保存原任务 ID。
    `details` 保存删除前的状态、版本和配送日期。
    `entity_id` 是逻辑引用，任务删除后日志仍保留。
 */

CREATE TABLE operation_logs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    actor_id BIGINT DEFAULT NULL,
    warehouse_id BIGINT DEFAULT NULL,
    action VARCHAR(64) NOT NULL,
    entity_type VARCHAR(32) NOT NULL,
    entity_id BIGINT NOT NULL,
    event_key VARCHAR(100) DEFAULT NULL,
    details JSON NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    PRIMARY KEY (id),
    UNIQUE KEY uk_operation_logs_event_key (event_key),
    KEY idx_operation_logs_entity (entity_type, entity_id, id)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
    COMMENT='关键业务操作日志';