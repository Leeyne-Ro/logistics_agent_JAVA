package com.leeyne.logistics.mapper;

import com.leeyne.logistics.entity.DispatchBatch;
import com.leeyne.logistics.entity.PlanningJob;
import org.apache.ibatis.annotations.*;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface DispatchBatchMapper {

    String BATCH_FILTERS = """
        <where>
            <if test="warehouseId != null">
                b.warehouse_id = #{warehouseId}
            </if>
            <if test="businessDate != null">
                and b.business_date = #{businessDate}
            </if>
            <if test="status != null">
                and b.status = #{status}
            </if>
        </where>
        """;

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

    @Select("""
        <script>
        select count(*)
        from dispatch_batches b
        """ + BATCH_FILTERS + """
        </script>
        """)
    long countByCondition(
            @Param("warehouseId") Long warehouseId,
            @Param("businessDate") LocalDate businessDate,
            @Param("status") String status
    );

    @Select("""
        <script>
        select b.id, b.batch_no, b.warehouse_id,
               JSON_UNQUOTE(JSON_EXTRACT(b.warehouse_snapshot, '$.name')) as warehouse_name,
               b.business_date, b.planned_departure_at,
               b.route_count, b.task_count, b.status,
               b.adopted_by, u.name as adopted_by_name, b.adopted_at
        from dispatch_batches b
        left join users u on u.id = b.adopted_by
        """ + BATCH_FILTERS + """
        order by b.created_at desc, b.id desc
        limit #{size} offset #{offset}
        </script>
        """)
    List<DispatchBatch> selectPage(
            @Param("warehouseId") Long warehouseId,
            @Param("businessDate") LocalDate businessDate,
            @Param("status") String status,
            @Param("offset") long offset,
            @Param("size") int size
    );

    @Select("""
        select b.*,
               JSON_UNQUOTE(JSON_EXTRACT(b.warehouse_snapshot, '$.name')) as warehouse_name,
               u.name as adopted_by_name
        from dispatch_batches b
        left join users u on u.id = b.adopted_by
        where b.id = #{batchId}
        """)
    DispatchBatch findById(@Param("batchId") long batchId);
}
