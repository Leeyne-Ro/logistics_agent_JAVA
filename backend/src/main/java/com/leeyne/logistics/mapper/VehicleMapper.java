package com.leeyne.logistics.mapper;

import com.leeyne.logistics.dto.query.VehicleQueryResult;
import com.leeyne.logistics.entity.Vehicle;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface VehicleMapper {

    @Select("select * from vehicles where id = #{id}")
    Vehicle getVehicleById(@Param("id") Long id);       // 内部业务数据

    @Select("""
            select v.id, v.plate_number, v.warehouse_id, w.name AS warehouse_name, v.capacity_weight_kg, v.capacity_volume_m3, v.enabled, v.remark, v.version, v.created_at, v.updated_at
            from vehicles v
            left join warehouses w on w.id = v.warehouse_id
            where v.id = #{id}
            """)
    VehicleQueryResult getVehicleDetailById(@Param("id") Long id);      // 带仓库名称的展示数据

    @Select("""
        <script>
        select * from vehicles
        where id in
        <foreach collection="ids" item="id" open="(" separator="," close=")">
            #{id}
        </foreach>
        </script>
        """)
    List<Vehicle> findByIds(@Param("ids") List<Long> ids);

    @Update("""
            update vehicles
            set plate_number = #{plateNumber}, capacity_weight_kg = #{capacityWeightKg}, capacity_volume_m3 = #{capacityVolumeM3}, remark = #{remark}, version = version + 1, updated_at = UTC_TIMESTAMP(6)
            where id = #{id} and version = #{version}
            """)
    int updateVehicleInfo(Vehicle vehicle);

    @Update("""
            update vehicles
            set enabled = #{enabled}, version = version + 1, updated_at = UTC_TIMESTAMP(6)
            where id = #{id} and version = #{version}
            """)
    int updateEnabled(@Param("id") Long id, @Param("enabled") Boolean enabled, @Param("version") Integer version);

    @Insert("""
            insert into vehicles (plate_number, warehouse_id, capacity_weight_kg, capacity_volume_m3, enabled, remark, version, created_at, updated_at) 
            values (#{plateNumber}, #{warehouseId}, #{capacityWeightKg}, #{capacityVolumeM3}, 1, #{remark}, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Vehicle vehicle);

    @Select("""
            <script>
                select v.id, v.plate_number, v.warehouse_id, 
                       w.name as warehouse_name, v.capacity_weight_kg, v.capacity_volume_m3, v.enabled, v.remark, v.version, v.created_at, v.updated_at
                from vehicles v
                left join warehouses w on w.id = v.warehouse_id
                <where>
                     <if test="plateNumber != null and plateNumber != ''">
                         AND v.plate_number LIKE CONCAT('%', #{plateNumber}, '%')
                     </if>
                     <if test="warehouseId != null">
                         AND v.warehouse_id = #{warehouseId}
                     </if>
                     <if test="enabled != null">
                         AND v.enabled = #{enabled}
                     </if>
                 </where>
                 ORDER BY v.id DESC
                 LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<VehicleQueryResult> selectPage(   // 车牌关键词、仓库和启用状态
            @Param("plateNumber") String plateNumber,
            @Param("warehouseId") Long warehouseId,
            @Param("enabled") Boolean enabled,
            @Param("offset") long offset,
            @Param("size") int size
    );

    @Select("""
            <script>
            select count(*)
            from vehicles
            <where>
                 <if test="plateNumber != null and plateNumber != ''">
                     AND plate_number LIKE CONCAT('%', #{plateNumber}, '%')
                 </if>
                 <if test="warehouseId != null">
                     AND warehouse_id = #{warehouseId}
                 </if>
                 <if test="enabled != null">
                     AND enabled = #{enabled}
                 </if>
            </where>
            </script>
            """)
    long countByCondition(
            @Param("plateNumber") String plateNumber,
            @Param("warehouseId") Long warehouseId,
            @Param("enabled") Boolean enabled
    );

    @Select("select count(*) from vehicles where plate_number = #{plateNumber} and (#{excludeId} is null or id != #{excludeId})")
    long countByPlateNumber(@Param("plateNumber") String plateNumber, @Param("excludeId") Long excludeId);    // 车牌重复检查

    @Select("""
        <script>
        select * from vehicles
        where id in
        <foreach collection="ids" item="id" open="(" separator="," close=")">
            #{id}
        </foreach>
        order by id
        for update
        </script>
        """)
    List<Vehicle> findByIdsForUpdate(@Param("ids") List<Long> ids);

}
