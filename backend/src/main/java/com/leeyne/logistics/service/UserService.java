package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.query.UserQueryResult;
import com.leeyne.logistics.dto.request.user.UserCreateRequest;
import com.leeyne.logistics.dto.request.user.UserPasswordResetRequest;
import com.leeyne.logistics.dto.request.user.UserStatusUpdateRequest;
import com.leeyne.logistics.dto.request.user.UserUpdateRequest;
import com.leeyne.logistics.dto.response.UserResponse;
import com.leeyne.logistics.entity.User;
import com.leeyne.logistics.entity.Warehouse;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.UserMapper;
import com.leeyne.logistics.mapper.WarehouseMapper;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.security.LoginUser;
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
    public final CurrentAccount currentAccount;

    public UserService(UserMapper userMapper, WarehouseMapper warehouseMapper, PasswordEncoder passwordEncoder, CurrentAccount currentAccount) {
        this.userMapper = userMapper;
        this.warehouseMapper = warehouseMapper;
        this.passwordEncoder = passwordEncoder;
        this.currentAccount = currentAccount;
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

        UserQueryResult userDetail = userMapper.getUserDetailById(id);

        if (userDetail == null){
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }

        LoginUser loginUser = currentAccount.getLoginUser();

        boolean isSystemAdmin = "system_admin".equals(loginUser.getRole());
        boolean isSelf = Objects.equals(loginUser.getId(), userDetail.getId());

        boolean isOwnWarehouseAdmin = "warehouse_admin".equals(loginUser.getRole())
                && loginUser.getWarehouseId() != null
                && Objects.equals(loginUser.getWarehouseId(), userDetail.getWarehouseId());

        if (!isSystemAdmin && !isSelf && !isOwnWarehouseAdmin) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        return userDetail;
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

        LoginUser loginUser = currentAccount.getLoginUser();
        Long queryWarehouseId;

        if ("system_admin".equals(loginUser.getRole())) {
            queryWarehouseId = warehouseId;
        } else if ("warehouse_admin".equals(loginUser.getRole()) && loginUser.getWarehouseId() != null) {

            if (warehouseId != null && !warehouseId.equals(loginUser.getWarehouseId())) {
                throw new BusinessException(ErrorCode.ACCESS_DENIED);
            }

            queryWarehouseId = loginUser.getWarehouseId();
        } else {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        String searchKeyword = keyword == null ? null : keyword.strip();
        String searchRole = role == null ? null : role.strip();

        long offset = (page - 1L) * size;

        long totalUsers = userMapper.countByCondition(searchKeyword, searchRole, enabled, queryWarehouseId);
        List<UserQueryResult> users = userMapper.selectPage(searchKeyword, searchRole, enabled, queryWarehouseId, offset, size);

        // 内部实体转换为响应 DTO
        List<UserResponse> userRecords = users.stream().map(UserResponse::from).toList();

        long totalPages = totalUsers / size + (totalUsers % size == 0 ? 0 : 1);

        return new PageResponse<>(userRecords, totalUsers, page, size, totalPages);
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

        LoginUser loginUser = currentAccount.getLoginUser();
        Long targetWarehouseId;     // 新用户最终所属的仓库

        if ("system_admin".equals(loginUser.getRole())) {
            targetWarehouseId = request.warehouseId();      // 系统管理员使用请求中的仓库
        } else if ("warehouse_admin".equals(loginUser.getRole()) && loginUser.getWarehouseId() != null) {

            if (!List.of("warehouse_admin", "dispatcher", "driver").contains(request.role())) {     // 限制可创建的角色
                throw new BusinessException(ErrorCode.ACCESS_DENIED);
            }

            if (request.warehouseId() != null && !request.warehouseId().equals(loginUser.getWarehouseId())) {       // 检查请求是否试图指定其他仓库
                throw new BusinessException(ErrorCode.ACCESS_DENIED);
            }

            targetWarehouseId = loginUser.getWarehouseId();
        } else {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        // 用户名统一小写，姓名和手机号去除首尾空白
        String username = request.username().strip().toLowerCase(Locale.ROOT);
        String name = request.name().strip();
        String phone = request.phone().strip();

        validateWarehouseAssignment(request.role(), targetWarehouseId);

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
        user.setWarehouseId(targetWarehouseId);

        try {
            int insertedRows = userMapper.insert(user);

            if (insertedRows != 1) {
                throw new IllegalStateException("新增用户异常");
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.USER_IDENTITY_CONFLICT, e);
        }

        return userMapper.getUserById(user.getId());
    }

    @Transactional
    public User updateUser(Long id, UserUpdateRequest request) {
        User existingUser = getUserById(id);

        checkUserManagementPermission(existingUser);

        return saveUserInfo(existingUser, request);
    }

    @Transactional
    public UserQueryResult updateOwnInfo(UserUpdateRequest request) {
        Long userId = currentAccount.getLoginUser().getId();
        saveUserInfo(getUserById(userId), request);
        return getUserDetailById(userId);
    }

    private User saveUserInfo(User existing, UserUpdateRequest request) {
        Long id = existing.getId();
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
            int updatedRows = userMapper.updateUserInfo(user);
            if (updatedRows != 1) {
                throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.USER_IDENTITY_CONFLICT, e);
        }
        return userMapper.getUserById(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public User updateUserStatus(Long id, UserStatusUpdateRequest request) {
        User selectedUser = getUserById(id);

        checkUserManagementPermission(selectedUser);

        Warehouse warehouse = null;     // 锁仓库

        if (selectedUser.getWarehouseId() != null) {
            warehouse = warehouseMapper.getWarehouseByIdForUpdate(selectedUser.getWarehouseId());

            // 系统管理员跳过
            if (warehouse == null) {
                throw new BusinessException(ErrorCode.WAREHOUSE_NOT_FOUND);
            }
        }

        User user = userMapper.getUserByIdForUpdate(id);        // 锁目标用户
        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }

        checkUserManagementPermission(user);

        LoginUser loginUser = currentAccount.getLoginUser();

        if (!request.enabled() && Objects.equals(loginUser.getId(), user.getId())) {    // 禁止停用自己
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        // 等待锁期间，用户可能已被修改，检查版本和仓库归属是否发生变化
        if (!user.getVersion().equals(request.version())
                || !Objects.equals(selectedUser.getWarehouseId(), user.getWarehouseId())) {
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
            int updatedRows = userMapper.updateEnabled(id, request.enabled(), request.version());

            if (updatedRows != 1) {
                throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.USER_IDENTITY_CONFLICT, e);
        }
        return getUserById(id);
    }

    // 检查用户管理的权限
    public void checkUserManagementPermission(User user) {
        LoginUser loginUser = currentAccount.getLoginUser();

        // 系统管理员可以管理所有用户
        if ("system_admin".equals(loginUser.getRole())) return;

        // 仓库管理员只能管理自己仓库的 非系统管理员 账号
        if ("warehouse_admin".equals(loginUser.getRole())
                && loginUser.getWarehouseId() != null
                && Objects.equals(loginUser.getWarehouseId(), user.getWarehouseId())
                && !"system_admin".equals(user.getRole())) {
            return;
        }

        throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }

    @Transactional
    public void resetPassword(Long id, UserPasswordResetRequest request) {

        if (id == null || id <= 0) {
            throw new BusinessException(ErrorCode.USER_ID_INVALID);
        }

        LoginUser loginUser = currentAccount.getLoginUser();

        if (Objects.equals(loginUser.getId(), id)) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        User user = userMapper.getUserByIdForUpdate(id);

        if (user == null) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }

        checkUserManagementPermission(user);

        if (!Objects.equals(user.getVersion(), request.version())) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

        String passwordHash = passwordEncoder.encode("123456");

        int updatedRows = userMapper.updatePassword(
                user.getId(),
                passwordHash,
                user.getVersion()
        );

        if (updatedRows != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }
    }
}
