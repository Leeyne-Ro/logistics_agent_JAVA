package com.leeyne.logistics.mapper;

import com.leeyne.logistics.dto.query.UserQueryResult;
import com.leeyne.logistics.entity.User;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface UserMapper {

    @Select("""
            select id, username, name, phone, password_hash, role, warehouse_id, enabled, version, auth_version, created_at, updated_at
            from users
            where id = #{id}
            """)
    User getUserById(@Param("id") Long id);

    @Select("""
            select u.id, u.username, u.name, u.phone, u.role, u.warehouse_id, w.name as warehouse_name, u.enabled, u.version, u.created_at, u.updated_at
            from users u
            left join warehouses w on w.id = u.warehouse_id
            where u.id = #{id}
            """)
    UserQueryResult getUserDetailById(@Param("id") Long id);

    @Select("""
            select id, username, name, phone, password_hash, role, warehouse_id, enabled, version, auth_version, created_at, updated_at
            from users
            where username = #{username}
            """)
    User getUserByUsername(@Param("username") String username);     // 用于登录

    @Select("""
        <script>
        select id, name, role, warehouse_id, enabled, version
        from users
        where id in
        <foreach collection="ids" item="id" open="(" separator="," close=")">
            #{id}
        </foreach>
        </script>
        """)
    List<User> findPlanningUsersByIds(@Param("ids") List<Long> ids);    // 查询所选用户

    @Insert("""
            insert into users (username, name, phone, password_hash, role, warehouse_id, enabled, version, created_at, updated_at)
            values (#{username}, #{name}, #{phone}, #{passwordHash}, #{role}, #{warehouseId}, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(User user);

    @Update("""
            update users
            set auth_version = CASE
                    WHEN username <> #{username} THEN auth_version + 1
                    ELSE auth_version
                END,
                username = #{username}, name = #{name}, phone = #{phone},
                version = version + 1, updated_at = UTC_TIMESTAMP(6)
            where id = #{id} and version = #{version}
            """)
    int updateUserInfo(User user);

    @Update("""
            update users 
            set enabled = #{enabled}, auth_version = auth_version + 1, version = version + 1, updated_at = UTC_TIMESTAMP(6) 
            where id = #{id} and version = #{version}
            """)
    int updateEnabled(
            @Param("id") Long id,
            @Param("enabled") Boolean enabled,
            @Param("version") Integer version
    );

    @Select("""
            <script>
                select u.id, u.username, u.name, u.phone, u.role, u.warehouse_id, w.name as warehouse_name, u.enabled, u.version, u.created_at, u.updated_at
                from users u
                left join warehouses w on w.id = u.warehouse_id
                <where>
                    <if test="keyword != null and keyword != ''">
                        AND (
                            u.username like CONCAT('%', #{keyword}, '%')
                            or u.name like CONCAT('%', #{keyword}, '%')
                            or u.phone like CONCAT('%', #{keyword}, '%')
                        )
                    </if>
                    <if test="role != null and role != ''">
                        and u.role = #{role}
                    </if>
                    <if test="enabled != null">
                        and u.enabled = #{enabled}
                    </if>
                    <if test="warehouseId != null">
                        and u.warehouse_id = #{warehouseId}
                    </if>
                </where>
                order by u.id desc
                limit #{size} offset #{offset}
            </script>
            """)
    List<UserQueryResult> selectPage(
            @Param("keyword") String keyword,     // 搜索用户名、姓名或手机号
            @Param("role") String role,        // 按角色筛选
            @Param("enabled") Boolean enabled,    // 按启用状态筛选
            @Param("warehouseId") Long warehouseId,   // 按所属仓库筛选
            @Param("offset") long offset,
            @Param("size") int size
    );

    @Select("""
            <script>
            select count(*) from users
            <where>
                 <if test="keyword != null and keyword != ''">
                    AND (
                        username like concat('%', #{keyword}, '%')
                        or name like concat('%', #{keyword}, '%')
                        or phone like concat('%', #{keyword}, '%')
                    )
                 </if>
                 <if test="role != null and role != ''">
                    and role = #{role}
                 </if>
                 <if test="enabled != null">
                    and enabled = #{enabled}
                 </if>
                 <if test="warehouseId != null">
                    and warehouse_id = #{warehouseId}
                 </if>
            </where>
            </script>
            """)
    long countByCondition(
            @Param("keyword") String keyword,     // 搜索用户名、姓名或手机号
            @Param("role") String role,        // 按角色筛选
            @Param("enabled") Boolean enabled,    // 按启用状态筛选
            @Param("warehouseId") Long warehouseId   // 按所属仓库筛选
    );

    @Select("""
            select count(*) from users 
            where username = #{username} 
            and (#{excludeId} is NULL or id != #{excludeId})
            """)
    long countByUsername(@Param("username") String username, @Param("excludeId") Long excludeId);

    @Select("""
            select count(*) from users 
            where phone = #{phone} and enabled = 1
            and (#{excludeId} is NULL or id != #{excludeId})
            """)
    long countByActivePhone(@Param("phone") String phone, @Param("excludeId") Long excludeId);

    @Select("""
            select count(*) from users 
            where warehouse_id = #{warehouseId} and enabled = 1 and role = 'warehouse_admin'
            """)
    long countActivateWarehouseAdmins(@Param("warehouseId") Long warehouseId);

    @Select("""
        SELECT id, username, name, phone, password_hash, role, warehouse_id, enabled, version, auth_version, created_at, updated_at
        FROM users
        WHERE id = #{id}
        FOR UPDATE
        """)
    User getUserByIdForUpdate(@Param("id") Long id);

    @Update("""
        update users
        set password_hash = #{passwordHash}, auth_version = auth_version + 1, version = version + 1, updated_at = UTC_TIMESTAMP(6)
        where id = #{id} and version = #{version}
        """)
    int updatePassword(Long id, String passwordHash, Integer version);

}
