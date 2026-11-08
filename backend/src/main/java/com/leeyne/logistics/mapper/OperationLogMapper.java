package com.leeyne.logistics.mapper;

import com.leeyne.logistics.entity.Task;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OperationLogMapper {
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
}
