package com.leeyne.logistics.mapper;

import com.leeyne.logistics.entity.Warehouse;
import org.apache.ibatis.annotations.*;

import java.math.BigDecimal;
import java.util.List;

/**
 * getWarehouseById()	按 ID 查询
 * insert()	            新增仓库
 * update()	            修改基础资料
 * updateEnabled()	    启用、停用
 * selectPage()	        按名称、启用状态分页查询
 * countByCondition()	统计符合条件的总数
 * countByLocation()	检查地址、经纬度组合重复
 */

@Mapper
public interface WarehouseMapper {

    @Select("select * from warehouses where id = #{id}")
    Warehouse getWarehouseById(@Param("id") Long id);

    @Insert("""
            insert into warehouses (name, address, longitude, latitude, enabled, remark, version, created_at, updated_at)
            values (#{name}, #{address}, #{longitude}, #{latitude}, 0, #{remark}, 1, UTC_TIMESTAMP(), UTC_TIMESTAMP())
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Warehouse warehouse);

    @Update("""
            update warehouses
            set name = #{name},
                address = #{address},
                longitude = #{longitude},
                latitude = #{latitude},
                remark = #{remark},
                version = version + 1,
                updated_at = UTC_TIMESTAMP()
            where id = #{id} and version = #{version}
            """)
    int updateWarehouseInfo(Warehouse warehouse);

    @Update("""
        update warehouses
        set enabled = #{enabled},
            version = version + 1,
            updated_at = UTC_TIMESTAMP()
        where id = #{id} and version = #{version}
        """)
    int updateEnabled(
            @Param("id") Long id,
            @Param("enabled") Boolean enabled,
            @Param("version") Integer version
    );

    @Select("""
            <script>
            select * from warehouses
            <where>
                 <if test="name != null and name != ''">
                     and name like CONCAT('%', #{name}, '%')
                 </if>
                 <if test="enabled != null">
                     and enabled = #{enabled}
                 </if>
            </where>
            order by id desc
            limit #{size} offset #{offset}
            </script>
            """)
    List<Warehouse> selectPage(
            @Param("name") String name,
            @Param("enabled") Boolean enabled,
            @Param("offset") long offset,
            @Param("size") int size
    );

    @Select("""
        <script>
        select COUNT(*) from warehouses
        <where>
            <if test="name != null and name != ''">
                and name like CONCAT('%', #{name}, '%')
            </if>
            <if test="enabled != null">
                and enabled = #{enabled}
            </if>
        </where>
        </script>
        """)
    long countByCondition(@Param("name") String name, @Param("enabled") Boolean enabled);

    @Select("""
            select COUNT(*) from warehouses
            where address = #{address} and longitude = #{longitude} and latitude = #{latitude}
            and (#{excludeId} is NULL or id != #{excludeId})
            """)
    long countByLocation(
            @Param("address") String address,
            @Param("longitude") BigDecimal longitude,
            @Param("latitude") BigDecimal latitude,
            @Param("excludeId") Long excludeId
    );

    @Select("select * from warehouses where id = #{id} for update")
    Warehouse getWarehouseByIdForUpdate(@Param("id") Long id);
}
