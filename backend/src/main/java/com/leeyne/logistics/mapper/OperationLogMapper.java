package com.leeyne.logistics.mapper;

import com.leeyne.logistics.entity.DispatchBatch;
import com.leeyne.logistics.entity.PlanningJob;
import com.leeyne.logistics.entity.Task;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OperationLogMapper {
    @Insert("""
        insert into operation_logs (actor_id, warehouse_id, action, entity_type, entity_id,
                                    event_key, details, created_at)
        values (NULL, #{warehouseId}, #{action}, #{entityType}, #{entityId},
                #{eventKey}, #{details}, UTC_TIMESTAMP(6))
        """)
    int insertSimulationEvent(@Param("warehouseId") long warehouseId, @Param("action") String action,
                              @Param("entityType") String entityType, @Param("entityId") long entityId,
                              @Param("eventKey") String eventKey, @Param("details") String details);

    @Insert("""
            insert into operation_logs (actor_id, warehouse_id, action, entity_type, entity_id, details, created_at)
            values (#{actorId}, #{task.warehouseId}, 'task_delete', 'delivery_task', #{task.id},
                JSON_OBJECT(
                    'status', #{task.status},
                    'version', #{task.version},
                    'businessDate', CAST(#{task.businessDate} AS CHAR)
                ),
                UTC_TIMESTAMP(6)
            )
            """)
    int insertTaskDelete(@Param("actorId") Long actorId, @Param("task") Task task);

    @Insert("""
        insert into operation_logs (actor_id, warehouse_id, action, entity_type, entity_id, details, created_at)
        values (
            #{actorId}, #{task.warehouseId}, #{action}, 'delivery_task', #{task.id},
            JSON_OBJECT(
                'fromStatus', #{task.status},
                'toStatus', #{nextStatus},
                'fromVersion', #{task.version},
                'toVersion', #{task.version} + 1
            ),
            UTC_TIMESTAMP(6)
        )
        """)
    int insertTaskStatusChange(
            @Param("actorId") Long actorId,
            @Param("task") Task task,
            @Param("action") String action,
            @Param("nextStatus") String nextStatus
    );

    @Insert("""
        insert into operation_logs (actor_id, warehouse_id, action,entity_type, entity_id, details, created_at)
        values (
            #{batch.adoptedBy}, #{batch.warehouseId}, 'planning_adopt',
            'dispatch_batch', #{batch.id},
            JSON_OBJECT(
                'jobId', #{jobId},
                'batchNo', #{batch.batchNo},
                'routeCount', #{batch.routeCount},
                'taskCount', #{batch.taskCount}
            ),
            UTC_TIMESTAMP(6)
        )
        """)
    int insertBatchAdopt(@Param("jobId") long jobId, @Param("batch") DispatchBatch batch);

    @Insert("""
        insert into operation_logs (actor_id, warehouse_id, action, entity_type, entity_id, details, created_at)
        values (
            #{actorId}, #{job.warehouseId}, 'planning_job_delete',
            'planning_job', #{job.id},
            JSON_OBJECT('status', #{job.status}),
            UTC_TIMESTAMP(6)
        )
        """)
    int insertPlanningJobDelete(
            @Param("actorId") long actorId,
            @Param("job") PlanningJob job
    );
}
