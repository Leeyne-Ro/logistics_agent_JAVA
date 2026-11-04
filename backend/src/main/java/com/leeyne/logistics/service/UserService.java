package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.query.UserQueryResult;
import com.leeyne.logistics.dto.request.UserCreateRequest;
import com.leeyne.logistics.dto.request.UserStatusUpdateRequest;
import com.leeyne.logistics.dto.request.UserUpdateRequest;
import com.leeyne.logistics.dto.response.UserResponse;
import com.leeyne.logistics.entity.User;
import com.leeyne.logistics.entity.Warehouse;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.UserMapper;
import com.leeyne.logistics.mapper.WarehouseMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
public class UserService {

    public final UserMapper userMapper;
    public final WarehouseMapper warehouseMapper;
    public final PasswordEncoder passwordEncoder;

    public UserService(UserMapper userMapper, WarehouseMapper warehouseMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.warehouseMapper = warehouseMapper;
        this.passwordEncoder = passwordEncoder;
    }

    public User getUserById(Long id) {
        if (id == null || id <= 0){
            throw new BusinessException(ErrorCode.USER_ID_INVALID);
        }

        User user = userMapper.getUserById(id);

        if (user == null){
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }

        return user;
    }

    public UserQueryResult getUserDetailById(Long id) {
        if (id == null || id <= 0){
            throw new BusinessException(ErrorCode.USER_ID_INVALID);
        }

        UserQueryResult result = userMapper.getUserDetailById(id);

        if (result == null){
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }

        return result;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> getUserPage(
            String keyword, String role, Boolean enabled, Long warehouseId, int page, int size
    ) {

        if (page<1) {
            throw new BusinessException(ErrorCode.PAGE_NUMBER_INVALID);
        }
        if (size <= 0 || size > 100){
            throw new BusinessException(ErrorCode.PAGE_SIZE_INVALID);
        }

        if (warehouseId != null && warehouseId <= 0){
            throw new BusinessException(ErrorCode.WAREHOUSE_ID_INVALID);
        }

        String searchKeyword = keyword == null ? null : keyword.strip();
        String searchRole = role == null ? null : role.strip();

        long offset = (page - 1L) * size;

        long total = userMapper.countByCondition(searchKeyword, searchRole, enabled, warehouseId);
        List<UserQueryResult> users = userMapper.selectPage(searchKeyword, searchRole, enabled, warehouseId, offset, size);

        // 内部实体转换为响应 DTO
        List<UserResponse> records = users.stream().map(UserResponse::from).toList();

        long totalPages = total / size + (total % size == 0 ? 0 : 1);

        return new PageResponse<>(records, total, page, size, totalPages);
    }

    // 内部校验
    public void validateWarehouseAssignment(String role, Long warehouseId) {
        // 系统管理员不绑定仓库
        if ("system_admin".equals(role)) {
            if (warehouseId != null) {
                throw new BusinessException(ErrorCode.USER_WAREHOUSE_INVALID);
            }
            return;
        }

        // 其他角色必须指定仓库
        if (warehouseId == null) {
            throw new BusinessException(ErrorCode.USER_WAREHOUSE_INVALID);
        }
        if (warehouseId <= 0) {
            throw new BusinessException(ErrorCode.WAREHOUSE_ID_INVALID);
        }

        // 仓库需存在，可以停用
        if (warehouseMapper.getWarehouseById(warehouseId) == null) {
            throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
        }
    }

    @Transactional
    public User createUser(UserCreateRequest request) {

        // 用户名统一小写，姓名和手机号去除首尾空白
        String username = request.username().strip().toLowerCase(Locale.ROOT);
        String name = request.name().strip();
        String phone = request.phone().strip();

        validateWarehouseAssignment(request.role(), request.warehouseId());

        // 分别检查用户名和启用手机号是否重复
        if (userMapper.countByUsername(username, null) > 0) {
            throw new BusinessException(ErrorCode.USER_IDENTITY_CONFLICT);
        }
        if (userMapper.countByActivePhone(phone, null) > 0) {
            throw new BusinessException(ErrorCode.USER_IDENTITY_CONFLICT);
        }

        User user = new User();
        user.setUsername(username);
        user.setName(name);
        user.setPhone(phone);
        user.setPasswordHash(passwordEncoder.encode("123456"));
        user.setRole(request.role());
        user.setWarehouseId(request.warehouseId());

        try {
            int row = userMapper.insert(user);

            if (row != 1) {
                throw new IllegalStateException("新增用户异常");
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.USER_IDENTITY_CONFLICT, e);
        }

        return userMapper.getUserById(user.getId());
    }

    @Transactional
    public User updateUser(Long id, UserUpdateRequest request) {
        User existing = getUserById(id);

        if (!existing.getVersion().equals(request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        String username = request.username().strip().toLowerCase(Locale.ROOT);
        String name = request.name().strip();
        String phone = request.phone().strip();

        // 用户名全局唯一
        if (userMapper.countByUsername(username,id) > 0) {
            throw new BusinessException(ErrorCode.USER_IDENTITY_CONFLICT);
        }

        // 手机号不能与启用中的账号重复, 如果当前用户为停用状态就不检查手机号重复
        if (Boolean.TRUE.equals(existing.getEnabled())
                && userMapper.countByActivePhone(phone,id) > 0) {
            throw new BusinessException(ErrorCode.USER_IDENTITY_CONFLICT);
        }

        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setName(name);
        user.setPhone(phone);
        user.setVersion(request.version());

        try {
            int row = userMapper.updateUserInfo(user);
            if (row != 1) {
                throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.USER_IDENTITY_CONFLICT, e);
        }
        return userMapper.getUserById(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public User updateUserStatus(Long id, UserStatusUpdateRequest request) {
        User initial = getUserById(id);

        // 锁仓库
        Warehouse warehouse = null;

        if (initial.getWarehouseId() != null) {
            warehouse = warehouseMapper.getWarehouseByIdForUpdate(initial.getWarehouseId());

            // 系统管理员跳过
            if (warehouse == null) {
                throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
            }
        }

        // 锁目标用户
        User user = userMapper.getUserByIdForUpdate(id);
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }

        // 等待锁期间，用户可能已被修改，检查版本和仓库归属是否发生变化
        if (!user.getVersion().equals(request.version())
                || !Objects.equals(initial.getWarehouseId(), user.getWarehouseId())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        if (Objects.equals(user.getEnabled(), request.enabled())) {
            return user;
        }

        // 启用要检查手机号是否被其他启用账号使用
        if (request.enabled()
                && userMapper.countByActivePhone(user.getPhone(),id) > 0) {
            throw new BusinessException(ErrorCode.USER_IDENTITY_CONFLICT);
        }

        // 停用仓库管理员，则检查是否导致启用仓库无管理员
        if (!request.enabled()
                && "warehouse_admin".equals(user.getRole())
                && warehouse != null
                && Boolean.TRUE.equals(warehouse.getEnabled())
                && userMapper.countActivateWarehouseAdmins(warehouse.getId()) <= 1) {
            throw new BusinessException(ErrorCode.WAREHOUSE_ADMIN_REQUIRED);
        }

        // 更新
        try {
            int row = userMapper.updateEnabled(id, request.enabled(), request.version());

            if (row != 1) {
                throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.USER_IDENTITY_CONFLICT, e);
        }
        return getUserById(id);
    }
}
