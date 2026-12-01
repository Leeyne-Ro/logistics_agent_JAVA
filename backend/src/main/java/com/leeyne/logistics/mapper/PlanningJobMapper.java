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
                j.warehouse_id = #{warehouseId}
            </if>
        </where>
        """;

    @Select("<script>select count(*) from planning_jobs j " + JOB_FILTERS + "</script>")
    long countByWarehouse(@Param("warehouseId") Long warehouseId);

    @Select("""
        <script>
        select j.id, j.warehouse_id, w.name as warehouse_name, j.business_date,
               j.requested_by, u.name as requested_by_name, j.task_count,
               j.planned_departure_at, j.status, j.created_at
        from planning_jobs j
        left join warehouses w on w.id = j.warehouse_id
        left join users u on u.id = j.requested_by
        """ + JOB_FILTERS + """
        order by j.created_at desc, j.id desc
        limit #{size} offset #{offset}
        </script>
        """)
    List<PlanningJob> selectPage(
            @Param("warehouseId") Long warehouseId,
            @Param("offset") long offset,
            @Param("size") int size
    );

    @Select("""
        select id
        from planning_jobs
        where status = 'queued'
        or (status = 'running' and lease_expires_at <= utc_timestamp(6))
        order by created_at, id
        limit 1
        """)
    Long findNextClaimableId();

    @Update("""
        update planning_jobs
        set status = 'running',
            stage = null,
            execution_token = #{token},
            lease_expires_at = timestampadd(second, #{leaseSeconds}, utc_timestamp(6)),
            started_at = coalesce(started_at, utc_timestamp(6)),
            updated_at = utc_timestamp(6)
        where id = #{id}
          and (
              status = 'queued'
              or (status = 'running' and lease_expires_at <= utc_timestamp(6))
          )
        """)
    int claim(
            @Param("id") long id,
            @Param("token") String token,
            @Param("leaseSeconds") int leaseSeconds
    );

    @Update("""
        update planning_jobs
        set status = 'failed',
            stop_reason = #{reason},
            error_message = #{message},
            execution_token = null,
            lease_expires_at = null,
            finished_at = utc_timestamp(6),
            updated_at = utc_timestamp(6)
        where id = #{id}
          and status = 'running'
          and execution_token = #{token}
          and lease_expires_at > utc_timestamp(6)
        """)
    int markFailed(
            @Param("id") long id,
            @Param("token") String token,
            @Param("reason") String reason,
            @Param("message") String message
    );

    String ACTIVE_EXECUTION = """
            where id = #{id} and status = 'running'
              and execution_token = #{token}
              and lease_expires_at > utc_timestamp(6)
            """;

    @Select("select * from planning_jobs " + ACTIVE_EXECUTION)
    PlanningJob findActiveExecution(@Param("id") long id, @Param("token") String token);

    @Update("""
            update planning_jobs
            set status = 'succeeded', stage = null, matrix_snapshot = #{matrix},
                execution_token = null, lease_expires_at = null,
                finished_at = utc_timestamp(6), updated_at = utc_timestamp(6)
            """ + ACTIVE_EXECUTION)
    int markSucceeded(@Param("id") long id, @Param("token") String token, @Param("matrix") String matrix);

    @Insert("""
            insert into planning_job_results (job_id, result_snapshot, created_at)
            values (#{jobId}, #{result}, utc_timestamp(6))
            """)
    int insertResult(@Param("jobId") long jobId, @Param("result") String result);

    @Select("select id, warehouse_id, status, input_snapshot, stop_reason from planning_jobs where id = #{jobId}")
    PlanningJob findJobById(@Param("jobId") long jobId);

    @Select("""
        select id, warehouse_id, status, input_snapshot, stop_reason
        from planning_jobs
        where id = #{jobId}
        for update
        """)
    PlanningJob findJobByIdForUpdate(@Param("jobId") long jobId);

    @Select("select result_snapshot from planning_job_results where job_id = #{jobId}")
    String findResultSnapshot(@Param("jobId") long jobId);

    @Select("select matrix_snapshot from planning_jobs where id = #{jobId}")
    String findMatrixSnapshot(@Param("jobId") long jobId);

    @Update("""
        update planning_job_results
        set adopted_batch_id = #{batchId}
        where job_id = #{jobId} and adopted_batch_id is null
        """)
    int markAdopted(@Param("jobId") long jobId, @Param("batchId") long batchId);

    @Select("""
        select map_snapshot
        from planning_job_results
        where job_id = #{jobId}
        """)
    String findMapSnapshot(@Param("jobId") long jobId);

    @Update("""
        update planning_job_results
        set map_snapshot = #{mapSnapshot}
        where job_id = #{jobId}
          and map_snapshot is null
        """)
    int saveMapSnapshotIfAbsent(@Param("jobId") long jobId, @Param("mapSnapshot") String mapSnapshot);

    @Delete("""
        delete from planning_job_results
        where job_id = #{jobId}
        """)
    int deleteResultByJobId(@Param("jobId") long jobId);

    @Delete("""
        delete from planning_jobs
        where id = #{jobId}
        """)
    int deleteById(@Param("jobId") long jobId);
}
