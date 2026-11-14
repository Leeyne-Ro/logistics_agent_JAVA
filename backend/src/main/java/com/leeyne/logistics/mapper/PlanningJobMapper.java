package com.leeyne.logistics.mapper;

import com.leeyne.logistics.entity.PlanningJob;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface PlanningJobMapper {

    @Select("""
            select id, warehouse_id, request_hash, status, created_at 
            from planning_jobs
            where warehouse_id = #{warehouseId} and request_key = #{requestKey}
            """)
    PlanningJob findByRequestKey(@Param("warehouseId") long warehouseId, @Param("requestKey") String requestKey);

    @Insert("""
        insert into planning_jobs (warehouse_id, business_date, requested_by, request_key, request_hash, task_count, planned_departure_at, input_snapshot, solver_options, status, created_at, updated_at)
        values (
            #{warehouseId}, #{businessDate}, #{requestedBy},
            #{requestKey}, #{requestHash}, #{taskCount}, #{plannedDepartureAt},
            #{inputSnapshot}, #{solverOptions}, 'queued',
            UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
        )
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertQueued(PlanningJob job);

    String JOB_FILTERS = """
        <where>
            <if test="warehouseId != null">
                warehouse_id = #{warehouseId}
            </if>
        </where>
        """;

    @Select("<script>select count(*) from planning_jobs " + JOB_FILTERS + "</script>")
    long countByWarehouse(@Param("warehouseId") Long warehouseId);

    @Select("""
        <script>
        select id, warehouse_id, business_date, requested_by, task_count, planned_departure_at, status, created_at
        from planning_jobs
        """ + JOB_FILTERS + """
        order by created_at desc, id desc
        limit #{size} offset #{offset}
        </script>
        """)
    List<PlanningJob> selectPage(
            @Param("warehouseId") Long warehouseId,
            @Param("offset") long offset,
            @Param("size") int size
    );
}
