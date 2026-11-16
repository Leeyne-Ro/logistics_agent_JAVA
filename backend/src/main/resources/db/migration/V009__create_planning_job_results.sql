CREATE TABLE planning_job_results (
    job_id BIGINT NOT NULL PRIMARY KEY,
    result_snapshot JSON NOT NULL,
    created_at DATETIME(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
