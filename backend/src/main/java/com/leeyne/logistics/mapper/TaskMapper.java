package com.leeyne.logistics.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TaskMapper {

    @Select("""
            select count(*) from delivery_tasks
            where store_id = #{storeId} and status in ('pending_ready', 'ready')
            """)
    long countUnassignedByStoreId(@Param("storeId") Long storeId);
}
