package com.leeyne.logistics.mapper;

import com.leeyne.logistics.entity.Store;

import org.apache.ibatis.annotations.*;
import org.hibernate.validator.constraints.ISBN;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface StoreMapper {

    @Select("select * from stores where id = #{id}")
    Store getStoreById(@Param("id") Long id);

    @Insert("""
            insert into stores (name, address, longitude, latitude, default_receive_start, default_receive_end, 
                                default_service_duration_seconds, enabled, remark, version, created_at, updated_at) 
            values (#{name}, #{address}, #{longitude}, #{latitude}, #{defaultReceiveStart}, #{defaultReceiveEnd}, 
                    #{defaultServiceDurationSeconds}, 1, #{remark}, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Store store);

    @Update("""
            update stores 
            set name = #{name}, address = #{address}, longitude = #{longitude}, latitude = #{latitude},
                default_receive_start = #{defaultReceiveStart}, default_receive_end = #{defaultReceiveEnd}, 
                default_service_duration_seconds = #{defaultServiceDurationSeconds}, 
                remark = #{remark}, version = version + 1, updated_at = UTC_TIMESTAMP(6)
            where id = #{id} and version = #{version}
            """)
    int updateStoreInfo(Store store);

    @Update("""
        update stores
        set enabled = #{enabled},
            version = version + 1,
            updated_at = UTC_TIMESTAMP(6)
        where id = #{id} and version = #{version}
        """)
    int updateEnabled(@Param("id") Long id, @Param("enabled") Boolean enabled, @Param("version") Integer version);

    @Select("""
            <script>
            select * from stores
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
    List<Store> selectPage(
            @Param("name") String name,
            @Param("enabled") Boolean enabled,
            @Param("offset") long offset,
            @Param("size") int size
    );

    @Select("""
        <script>
        select COUNT(*) from stores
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
            select count(*) from stores
            where address = #{address} and longitude = #{longitude} 
              and latitude = #{latitude} and (#{excludeId} is null or id != #{excludeId})
            """)
    long countByLocation(
            @Param("address") String address,
            @Param("longitude") BigDecimal longitude,
            @Param("latitude") BigDecimal latitude,
            @Param("excludeId") Long excludeId
    );

    @Select("select * from stores where id = #{id} for update")
    Store getStoreByIdForUpdate(@Param("id") Long id);

    @Select("""
        <script>
        select * from stores
        where id in
        <foreach collection="ids" item="id" open="(" separator="," close=")">
            #{id}
        </foreach>
        </script>
        """)
    List<Store> findByIds(@Param("ids") List<Long> ids);

}
