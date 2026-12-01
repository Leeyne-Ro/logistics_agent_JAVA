package com.leeyne.logistics.mapper;

import com.leeyne.logistics.entity.DispatchBatch;
import com.leeyne.logistics.entity.Route;
import com.leeyne.logistics.entity.RouteStop;
import com.leeyne.logistics.entity.Task;
import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface DispatchSimulationMapper {
    @Select("SELECT UTC_TIMESTAMP(6)")
    LocalDateTime currentUtcTime();

    @Select("""
        select b.id from dispatch_batches b
        where b.id > #{afterId} and b.status in ('pending_departure', 'delivering')
          and exists (
            select 1 from routes r where r.batch_id = b.id
              and ((r.status = 'assigned' and r.planned_departure_at <= #{now})
                or (r.status = 'delivering' and (r.planned_return_at <= #{now}
                  or exists (select 1 from route_stops s where s.route_id = r.id
                             and s.status = 'pending' and s.departure_at <= #{now}))))
          )
        order by b.id limit #{size}
        """)
    List<Long> findDueBatchIds(@Param("now") LocalDateTime now, @Param("afterId") long afterId, @Param("size") int size);

    @Select("select * from dispatch_batches where id = #{id}")
    DispatchBatch findBatch(@Param("id") long id);

    @Select("select * from dispatch_batches where id = #{id} for update")
    DispatchBatch lockBatch(@Param("id") long id);

    @Select("select * from delivery_tasks where batch_id = #{batchId} order by id for update")
    List<Task> lockTasks(@Param("batchId") long batchId);

    @Select("select * from routes where batch_id = #{batchId} order by id for update")
    List<Route> lockRoutes(@Param("batchId") long batchId);

    @Select("""
        select s.* from route_stops s join routes r on r.id = s.route_id
        where r.batch_id = #{batchId} order by s.route_id, s.sequence_no for update
        """)
    List<RouteStop> lockStops(@Param("batchId") long batchId);

    @Update("""
        update routes set status = 'delivering', simulated_departed_at = planned_departure_at, updated_at = UTC_TIMESTAMP(6)
        where id = #{routeId} and status = 'assigned'
        """)
    int departRoute(@Param("routeId") long routeId);

    @Update("""
        update delivery_tasks set status = 'delivering', version = version + 1, updated_at = UTC_TIMESTAMP(6)
        where route_id = #{route.id} and batch_id = #{route.batchId}
          and warehouse_id = #{route.warehouseId} and status = 'assigned'
        """)
    int departTasks(@Param("route") Route route);

    @Update("""
        update delivery_tasks set status = 'completed', version = version + 1, updated_at = UTC_TIMESTAMP(6)
        where id = #{taskId} and route_id = #{route.id} and batch_id = #{route.batchId}
          and warehouse_id = #{route.warehouseId} and status = 'delivering'
        """)
    int completeTask(@Param("route") Route route, @Param("taskId") long taskId);

    @Update("""
        update route_stops set status = 'completed', simulated_completed_at = departure_at, updated_at = UTC_TIMESTAMP(6)
        where id = #{stopId} and status = 'pending'
        """)
    int completeStop(@Param("stopId") long stopId);

    @Select("select count(*) from delivery_tasks where route_id = #{routeId} and status <> 'completed'")
    long countUnfinishedTasks(@Param("routeId") long routeId);

    @Update("""
        update routes set status = 'completed', simulated_completed_at = planned_return_at, updated_at = UTC_TIMESTAMP(6)
        where id = #{routeId} and status = 'delivering'
        """)
    int returnRoute(@Param("routeId") long routeId);

    @Update("""
        update dispatch_batches set status = #{toStatus}, version = version + 1, updated_at = UTC_TIMESTAMP(6)
        where id = #{batchId} and status = #{fromStatus}
        """)
    int changeBatchStatus(@Param("batchId") long batchId, @Param("fromStatus") String fromStatus, @Param("toStatus") String toStatus);
}
