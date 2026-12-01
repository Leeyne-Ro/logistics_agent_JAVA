package com.leeyne.logistics.mapper;

import com.leeyne.logistics.entity.Route;
import com.leeyne.logistics.entity.RouteStop;
import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface RouteMapper {
    @Select("""
            select count(*)
            from routes
            where status in ('assigned', 'delivering')
              and (vehicle_id = #{vehicleId} or driver_id = #{driverId})
              and planned_departure_at < #{returnAt}
              and planned_return_at > #{departureAt}
            """)
    long countResourceConflicts(
            @Param("vehicleId") long vehicleId,
            @Param("driverId") long driverId,
            @Param("departureAt") LocalDateTime departureAt,
            @Param("returnAt") LocalDateTime returnAt
    );

    @Insert("""
        insert into routes (
            batch_id, warehouse_id, vehicle_id, driver_id, status,
            planned_departure_at, planned_return_at, latest_return_at,
            distance_m, travel_seconds, waiting_seconds, service_seconds,
            total_weight_kg, total_volume_m3,
            resource_snapshot, map_snapshot,
            created_at, updated_at
        )
        values (
            #{batchId}, #{warehouseId}, #{vehicleId}, #{driverId}, 'assigned',
            #{plannedDepartureAt}, #{plannedReturnAt}, #{latestReturnAt},
            #{distanceM}, #{travelSeconds}, #{waitingSeconds}, #{serviceSeconds},
            #{totalWeightKg}, #{totalVolumeM3},
            #{resourceSnapshot}, #{mapSnapshot},
            UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
        )
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Route route);

    @Insert("""
        insert into route_stops (
            route_id, task_id, sequence_no, task_snapshot,
            arrival_at, service_start_at, departure_at,
            status, created_at, updated_at
        )
        values (
            #{routeId}, #{taskId}, #{sequenceNo}, #{taskSnapshot},
            #{arrivalAt}, #{serviceStartAt}, #{departureAt},
            'pending', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
        )
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertStop(RouteStop stop);

    @Select("""
        select * from routes
        where batch_id = #{batchId}
        order by id
        """)
    List<Route> findByBatchId(@Param("batchId") long batchId);

    @Select("""
        select s.* from route_stops s
        join routes r on r.id = s.route_id
        where r.batch_id = #{batchId}
        order by s.route_id, s.sequence_no
        """)
    List<RouteStop> findStopsByBatchId(@Param("batchId") long batchId);
}
