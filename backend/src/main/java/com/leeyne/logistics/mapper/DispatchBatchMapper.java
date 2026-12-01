package com.leeyne.logistics.mapper;

import com.leeyne.logistics.entity.DispatchBatch;
import com.leeyne.logistics.entity.PlanningJob;
import org.apache.ibatis.annotations.*;

@Mapper
public interface DispatchBatchMapper {
    @Insert("""
            insert into dispatch_batches (
                batch_no, warehouse_id, business_date,
                planned_departure_at, warehouse_snapshot,
                route_count, task_count, status,
                adopted_by, adopted_at, version,
                created_at, updated_at
            )
            values (
                #{batchNo}, #{warehouseId}, #{businessDate},
                #{plannedDepartureAt}, #{warehouseSnapshot},
                #{routeCount}, #{taskCount}, 'pending_departure',
                #{adoptedBy}, #{adoptedAt}, 1,
                UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(DispatchBatch batch);

    @Select("""
        select b.*
        from planning_job_results r
        join dispatch_batches b on b.id = r.adopted_batch_id
        where r.job_id = #{jobId}
        """)
    DispatchBatch findAdoptedByJobId(@Param("jobId") long jobId);

    @Select("""
        select id, warehouse_id, status, input_snapshot, stop_reason
        from planning_jobs
        where id = #{jobId}
        for update
        """)
    PlanningJob findJobByIdForUpdate(@Param("jobId") long jobId);
}
