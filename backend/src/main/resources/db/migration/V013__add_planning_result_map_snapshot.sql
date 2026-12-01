ALTER TABLE planning_job_results
    ADD COLUMN map_snapshot JSON DEFAULT NULL
    COMMENT '本次候选的地图数据：仓库、停靠点及道路折线'
        AFTER result_snapshot;