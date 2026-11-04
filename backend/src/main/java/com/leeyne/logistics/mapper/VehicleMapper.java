package com.leeyne.logistics.mapper;

import com.leeyne.logistics.entity.Vehicle;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface VehicleMapper {

    @Select("select * from vehicles where id = #{id}")
    Vehicle getVehicleById(@Param("id") Long id);

    int updateVehicleInfo(Vehicle vehicle);

    int updateEnabled(@Param("id") Long id, @Param("enabled") Boolean enabled, @Param("version") Integer version);

    List<Vehicle> selectPage(   // 车牌关键词、仓库和启用状态
            @Param("plateNumber") String plateNumber,
            @Param("warehouseId") Long warehouseId,
            @Param("enabled") Boolean enabled,
            @Param("offset") long offset,
            @Param("size") int size
    );

    long countByCondition(
            @Param("plateNumber") String plateNumber,
            @Param("warehouseId") Long warehouseId,
            @Param("enabled") Boolean enabled
    );

    long countByPlateNumber(@Param("plateNumber") String plateNumber, @Param("warehouseId") Long excludeId);    // 车牌重复检查

}
