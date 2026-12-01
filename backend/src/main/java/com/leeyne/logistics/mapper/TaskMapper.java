package com.leeyne.logistics.mapper;

import com.leeyne.logistics.entity.Store;
import com.leeyne.logistics.entity.Task;
import org.apache.ibatis.annotations.*;
import org.springframework.security.core.parameters.P;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface TaskMapper {

    String TASK_WITH_NAMES = """
            select t.*, w.name as warehouse_name,
                   u.username as cancelled_by_username, u.name as cancelled_by_name
            from delivery_tasks t
            left join warehouses w on w.id = t.warehouse_id
            left join users u on u.id = t.cancelled_by
            """;

    @Select("""
            select count(*) from delivery_tasks
            where store_id = #{storeId} and status in ('pending_ready', 'ready')
            """)
    long countUnassignedByStoreId(@Param("storeId") Long storeId);

    @Select(TASK_WITH_NAMES + "where t.id = #{id}")
    Task getTaskById(@Param("id") Long id);

    @Select("<script>" + TASK_WITH_NAMES + """
        where t.warehouse_id = #{warehouseId} and t.id in
        <foreach collection="ids" item="id" open="(" separator="," close=")">
            #{id}
        </foreach>
        order by t.id
        </script>
        """)
    List<Task> findDetailsByIds(@Param("warehouseId") long warehouseId, @Param("ids") List<Long> ids);

    @Select("""
        <script>
        select * from delivery_tasks
        where id in
        <foreach collection="ids" item="id" open="(" separator="," close=")">
            #{id}
        </foreach>
        order by id
        </script>
        """)
    List<Task> findByIds(@Param("ids") List<Long> ids);

    @Select("""
        <script>
        select * from delivery_tasks
        where id in
        <foreach collection="ids" item="id" open="(" separator="," close=")">
            #{id}
        </foreach>
        order by id
        for update
        </script>
        """)
    List<Task> findByIdsForUpdate(@Param("ids") List<Long> ids);    // 规划时，锁任务

    @Update("""
        <script>
        update delivery_tasks
        set planning_submitted = 1
        where planning_submitted = 0
          and id in
        <foreach collection="ids" item="id" open="(" separator="," close=")">
            #{id}
        </foreach>
        </script>
        """)
    int markPlanningSubmitted(@Param("ids") List<Long> ids);    // 批量标记

    @Insert("""
            insert into delivery_tasks (warehouse_id, store_id, business_date, external_task_no, source_type,
                                        store_name_snapshot, delivery_address, longitude, latitude, weight_kg, volume_m3,
                                        receive_window_start, receive_window_end, service_duration_seconds, remark,
                                        status, planning_submitted, created_by, updated_by, version, created_at, updated_at)
            values (#{warehouseId}, #{storeId}, #{businessDate}, #{externalTaskNo}, #{sourceType}, #{storeNameSnapshot}, #{deliveryAddress},
                    #{longitude}, #{latitude}, #{weightKg}, #{volumeM3}, #{receiveWindowStart}, #{receiveWindowEnd}, #{serviceDurationSeconds}, #{remark},
                    'pending_ready', 0, #{createdBy}, #{updatedBy}, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Task task);

    @Select("""
        <script>
        select COUNT(*) from delivery_tasks
        <where>
            <if test="warehouseId != null">
                and warehouse_id = #{warehouseId}
            </if>
            <if test="businessDate != null">
                and business_date = #{businessDate}
            </if>
            <if test="status != null">
                and status = #{status}
            </if>
        </where>
        </script>
        """)
    long countByCondition(@Param("warehouseId") Long warehouseId, @Param("businessDate") LocalDate businessDate, @Param("status") String status);

    @Select("<script>" + TASK_WITH_NAMES + """
            <where>
                <if test="warehouseId != null">
                    and t.warehouse_id = #{warehouseId}
                </if>
                <if test="businessDate != null">
                    and t.business_date = #{businessDate}
                </if>
                <if test="status != null">
                    and t.status = #{status}
                </if>
            </where>
            order by t.id desc
            limit #{size} offset #{offset}
            </script>
            """)
    List<Task> selectPage(
            @Param("warehouseId") Long warehouseId,
            @Param("businessDate") LocalDate businessDate,
            @Param("status") String status,
            @Param("offset") long offset,
            @Param("size") int size
    );

    @Update("""
        update delivery_tasks
        set store_id = #{storeId},
            store_name_snapshot = #{storeNameSnapshot},
            delivery_address = #{deliveryAddress},
            longitude = #{longitude},
            latitude = #{latitude},
            business_date = #{businessDate},
            weight_kg = #{weightKg},
            volume_m3 = #{volumeM3},
            receive_window_start = #{receiveWindowStart},
            receive_window_end = #{receiveWindowEnd},
            service_duration_seconds = #{serviceDurationSeconds},
            remark = #{remark},
            status = #{status},
            updated_by = #{updatedBy},
            updated_at = UTC_TIMESTAMP(6),
            version = version + 1
        where id = #{id}
          and version = #{version}
          and status in ('pending_ready', 'ready')
        """)
    int updateTask(Task task);

    @Update("""
        update delivery_tasks
        set status = 'ready',
            updated_by = #{updatedBy},
            updated_at = UTC_TIMESTAMP(6),
            version = version + 1
        where id = #{id}
          and version = #{version}
          and status = 'pending_ready'
        """)
    int markReady(@Param("id") Long id, @Param("version") Integer version, @Param("updatedBy") Long updatedBy);

    @Update("""
        update delivery_tasks
        set cancelled_from_status = status,
            status = 'cancelled',
            cancel_reason = #{reason},
            cancelled_by = #{operatorId},
            cancelled_at = UTC_TIMESTAMP(6),
            updated_by = #{operatorId},
            updated_at = UTC_TIMESTAMP(6),
            version = version + 1
        where id = #{id}
          and version = #{version}
          and status in ('pending_ready', 'ready')
        """)
    int cancelTask(
            @Param("id") Long id,
            @Param("version") Integer version,
            @Param("reason") String reason,
            @Param("operatorId") Long operatorId
    );

    @Delete("""
        delete from delivery_tasks
        where id = #{id}
          and version = #{version}
          and planning_submitted = 0
          and batch_id is null
          and route_id is null
          and (
            status = 'pending_ready'
            or (status = 'cancelled' and cancelled_from_status in ('pending_ready', 'ready'))
          )
        """)
    int deleteTask(@Param("id") Long id, @Param("version") Integer version);

    @Select("""
        <script>
        select external_task_no
        from delivery_tasks
        where warehouse_id = #{warehouseId} and external_task_no in
          <foreach collection="numbers" item="number" open="(" separator="," close=")">
              #{number}
          </foreach>
        </script>
        """)
    List<String> findExistingExternalTaskNos(@Param("warehouseId") long warehouseId, @Param("numbers") List<String> numbers);

    @Update("""
        update delivery_tasks
        set batch_id = #{batchId},
            route_id = #{routeId},
            status = 'assigned',
            updated_by = #{actorId},
            version = version + 1,
            updated_at = UTC_TIMESTAMP(6)
        where id = #{taskId}
          and warehouse_id = #{warehouseId}
          and version = #{version}
          and status = 'ready'
          and batch_id is null
          and route_id is null
        """)
    int assignToRoute(
            @Param("taskId") long taskId,
            @Param("warehouseId") long warehouseId,
            @Param("version") int version,
            @Param("batchId") long batchId,
            @Param("routeId") long routeId,
            @Param("actorId") long actorId
    );
}
