package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.request.user.UserCreateRequest;
import com.leeyne.logistics.dto.query.UserQueryResult;
import com.leeyne.logistics.dto.request.user.UserStatusUpdateRequest;
import com.leeyne.logistics.dto.request.user.UserUpdateRequest;
import com.leeyne.logistics.entity.User;
import com.leeyne.logistics.entity.Warehouse;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.UserMapper;
import com.leeyne.logistics.mapper.WarehouseMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.security.LoginUser;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Pure business unit tests: no Spring context, SQL or Docker. */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {
    @Mock UserMapper userMapper;
    @Mock WarehouseMapper warehouseMapper;
    @Mock PasswordEncoder passwordEncoder;
    @Mock CurrentAccount currentAccount;

    @BeforeEach
    void defaultOperatorIsSystemAdministrator() {
        User operator = new User();
        operator.setId(999L); operator.setUsername("fixture_operator");
        operator.setPasswordHash("test-only-hash"); operator.setRole("system_admin");
        operator.setEnabled(true); operator.setAuthVersion(1);
        // Some validation tests deliberately stop before reading the operator.
        lenient().when(currentAccount.getLoginUser()).thenReturn(new LoginUser(operator));
    }

    @InjectMocks UserService service;

    private User user(boolean enabled) {
        User user = new User();
        user.setId(1L); user.setUsername("alice"); user.setName("Alice");
        user.setPhone("13800000001"); user.setRole("dispatcher"); user.setWarehouseId(10L);
        user.setEnabled(enabled); user.setVersion(3);
        return user;
    }

    private Warehouse warehouse(boolean enabled) {
        Warehouse warehouse = new Warehouse(); warehouse.setId(10L); warehouse.setEnabled(enabled);
        return warehouse;
    }

    @Test
    void invalidIdIsRejectedBeforeAccessingMapper() {
        assertEquals(ErrorCode.USER_ID_INVALID,
                assertThrows(BusinessException.class, () -> service.getUserById(0L)).getCode());
        verifyNoInteractions(userMapper);
    }

    @Test
    void missingUserBecomesBusinessError() {
        assertEquals(ErrorCode.USER_NOT_FOUND,
                assertThrows(BusinessException.class, () -> service.getUserById(1L)).getCode());
    }

    @Test
    void roleAndWarehouseMustAgree() {
        assertEquals(ErrorCode.USER_WAREHOUSE_INVALID,
                assertThrows(BusinessException.class, () -> service.validateWarehouseAssignment("system_admin", 10L)).getCode());
        assertEquals(ErrorCode.USER_WAREHOUSE_INVALID,
                assertThrows(BusinessException.class, () -> service.validateWarehouseAssignment("driver", null)).getCode());
        verifyNoInteractions(warehouseMapper);
    }

    @Test
    void nonAdminMustReferenceExistingWarehouse() {
        assertEquals(ErrorCode.WAREHOUSE_NOT_FOUND,
                assertThrows(BusinessException.class, () -> service.validateWarehouseAssignment("driver", 10L)).getCode());
    }

    @Test
    void createNormalizesIdentityAndEncodesDefaultPassword() {
        when(warehouseMapper.getWarehouseById(10L)).thenReturn(warehouse(false));
        when(passwordEncoder.encode("123456")).thenReturn("encoded-test-value");
        when(userMapper.insert(any())).thenAnswer(invocation -> {
            invocation.<User>getArgument(0).setId(7L); return 1;
        });
        when(userMapper.getUserById(7L)).thenReturn(user(true));
        service.createUser(new UserCreateRequest(" ALICE ", " Alice ", " 13800000001 ", "dispatcher", 10L));
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(saved.capture());
        assertEquals("alice", saved.getValue().getUsername());
        assertEquals("Alice", saved.getValue().getName());
        assertEquals("13800000001", saved.getValue().getPhone());
        assertEquals("encoded-test-value", saved.getValue().getPasswordHash());
        assertEquals(10L, saved.getValue().getWarehouseId());
    }

    @Test
    void duplicateUsernameStopsCreationBeforeEncoding() {
        when(userMapper.countByUsername("alice", null)).thenReturn(1L);
        assertEquals(ErrorCode.USER_IDENTITY_CONFLICT, assertThrows(BusinessException.class,
                () -> service.createUser(new UserCreateRequest("alice", "Alice", "13800000001", "system_admin", null))).getCode());
        verifyNoInteractions(passwordEncoder); verify(userMapper, never()).insert(any());
    }

    @Test
    void databaseDuplicateIsTranslatedAndCauseIsRetained() {
        when(passwordEncoder.encode("123456")).thenReturn("encoded");
        DuplicateKeyException cause = new DuplicateKeyException("test unique collision");
        when(userMapper.insert(any())).thenThrow(cause);
        BusinessException error = assertThrows(BusinessException.class,
                () -> service.createUser(new UserCreateRequest("alice", "Alice", "13800000001", "system_admin", null)));
        assertEquals(ErrorCode.USER_IDENTITY_CONFLICT, error.getCode()); assertSame(cause, error.getCause());
    }

    @Test
    void paginationUsesNormalizedFiltersAndLongOffset() {
        when(userMapper.countByCondition("alice", "driver", false, 10L)).thenReturn(21L);
        when(userMapper.selectPage("alice", "driver", false, 10L, 10L, 10)).thenReturn(List.of(detail(false)));
        var result = service.getUserPage(" alice ", " driver ", false, 10L, 2, 10);
        assertEquals(21, result.total()); assertEquals(3, result.totalPages()); assertEquals(1, result.records().size());
        assertEquals("Central warehouse", result.records().get(0).warehouseName());
        verify(userMapper).selectPage("alice", "driver", false, 10L, 10L, 10);
    }

    @Test
    void updateMustPassTargetIdAndClientVersionToMapper() {
        when(userMapper.getUserById(1L)).thenReturn(user(true));
        when(userMapper.updateUserInfo(any())).thenReturn(1);
        service.updateUser(1L, new UserUpdateRequest(" ALICE ", "Updated", "13800000002", 3));
        ArgumentCaptor<User> updated = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateUserInfo(updated.capture());
        assertEquals(1L, updated.getValue().getId(), "Missing ID makes real UPDATE affect zero rows");
        assertEquals(3, updated.getValue().getVersion());
        assertEquals("alice", updated.getValue().getUsername());
    }

    @Test
    void staleUpdateNeverWrites() {
        when(userMapper.getUserById(1L)).thenReturn(user(true));
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT, assertThrows(BusinessException.class,
                () -> service.updateUser(1L, new UserUpdateRequest("alice", "Alice", "13800000001", 2))).getCode());
        verify(userMapper, never()).updateUserInfo(any());
    }

    @Test
    void disabledUserBasicUpdateDoesNotRejectReusedPhone() {
        when(userMapper.getUserById(1L)).thenReturn(user(false));
        when(userMapper.updateUserInfo(any())).thenReturn(1);
        service.updateUser(1L, new UserUpdateRequest("alice", "Alice", "13800000002", 3));
        verify(userMapper, never()).countByActivePhone(anyString(), anyLong());
    }

    private User prepareStatus(boolean userEnabled, String role, boolean warehouseEnabled) {
        User user = user(userEnabled); user.setRole(role);
        when(userMapper.getUserById(1L)).thenReturn(user);
        when(warehouseMapper.getWarehouseByIdForUpdate(10L)).thenReturn(warehouse(warehouseEnabled));
        when(userMapper.getUserByIdForUpdate(1L)).thenReturn(user);
        return user;
    }

    @Test
    void sameStatusIsNoOp() {
        User user = prepareStatus(true, "dispatcher", false);
        assertSame(user, service.updateUserStatus(1L, new UserStatusUpdateRequest(true, 3)));
        verify(userMapper, never()).updateEnabled(anyLong(), anyBoolean(), anyInt());
    }

    @Test
    void lastAdminOfEnabledWarehouseCannotBeDisabled() {
        prepareStatus(true, "warehouse_admin", true);
        when(userMapper.countActivateWarehouseAdmins(10L)).thenReturn(1L);
        assertEquals(ErrorCode.WAREHOUSE_ADMIN_REQUIRED, assertThrows(BusinessException.class,
                () -> service.updateUserStatus(1L, new UserStatusUpdateRequest(false, 3))).getCode());
        verify(userMapper, never()).updateEnabled(anyLong(), anyBoolean(), anyInt());
    }

    @Test
    void warehouseLockPrecedesUserLockAndUpdate() {
        prepareStatus(true, "warehouse_admin", true);
        when(userMapper.countActivateWarehouseAdmins(10L)).thenReturn(2L);
        when(userMapper.updateEnabled(1L, false, 3)).thenReturn(1);
        service.updateUserStatus(1L, new UserStatusUpdateRequest(false, 3));
        var order = inOrder(warehouseMapper, userMapper);
        order.verify(userMapper).getUserById(1L);
        order.verify(warehouseMapper).getWarehouseByIdForUpdate(10L);
        order.verify(userMapper).getUserByIdForUpdate(1L);
        order.verify(userMapper).countActivateWarehouseAdmins(10L);
        order.verify(userMapper).updateEnabled(1L, false, 3);
    }

    @Test
    void phoneConflictPreventsReenable() {
        prepareStatus(false, "dispatcher", false);
        when(userMapper.countByActivePhone("13800000001", 1L)).thenReturn(1L);
        assertEquals(ErrorCode.USER_IDENTITY_CONFLICT, assertThrows(BusinessException.class,
                () -> service.updateUserStatus(1L, new UserStatusUpdateRequest(true, 3))).getCode());
        verify(userMapper, never()).updateEnabled(anyLong(), anyBoolean(), anyInt());
    }

    @Test
    void zeroAffectedRowsIsNotSuccess() {
        prepareStatus(true, "dispatcher", false);
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT, assertThrows(BusinessException.class,
                () -> service.updateUserStatus(1L, new UserStatusUpdateRequest(false, 3))).getCode());
    }

    @Test
    void lockedUserVersionIsCheckedInsteadOfInitialSnapshot() {
        User locked = prepareStatus(true, "dispatcher", false);
        locked.setVersion(4);
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT, assertThrows(BusinessException.class,
                () -> service.updateUserStatus(1L, new UserStatusUpdateRequest(false, 3))).getCode());
        verify(userMapper, never()).updateEnabled(anyLong(), anyBoolean(), anyInt());
    }

    private UserQueryResult detail(boolean enabled) {
        UserQueryResult result = new UserQueryResult();
        result.setId(1L); result.setUsername("alice"); result.setName("Alice");
        result.setPhone("13800000001"); result.setRole("driver");
        result.setWarehouseId(10L); result.setWarehouseName("Central warehouse");
        result.setEnabled(enabled); result.setVersion(3);
        return result;
    }

    @Test
    void detailUsesJoinedProjectionInsteadOfPasswordBearingEntity() {
        UserQueryResult expected = detail(true);
        when(userMapper.getUserDetailById(1L)).thenReturn(expected);
        assertSame(expected, service.getUserDetailById(1L));
        verify(userMapper, never()).getUserById(anyLong());
    }

    @Test
    void detailRejectsInvalidIdBeforeQuery() {
        assertEquals(ErrorCode.USER_ID_INVALID, assertThrows(BusinessException.class,
                () -> service.getUserDetailById(0L)).getCode());
        assertEquals(ErrorCode.USER_ID_INVALID, assertThrows(BusinessException.class,
                () -> service.getUserDetailById(null)).getCode());
        verifyNoInteractions(userMapper);
    }

    @Test
    void missingDetailUsesExistingNotFoundError() {
        assertEquals(ErrorCode.USER_NOT_FOUND, assertThrows(BusinessException.class,
                () -> service.getUserDetailById(99L)).getCode());
    }

    @Test
    void systemAdminDetailAllowsNullWarehouseFields() {
        UserQueryResult admin = detail(true);
        admin.setRole("system_admin"); admin.setWarehouseId(null); admin.setWarehouseName(null);
        when(userMapper.getUserDetailById(1L)).thenReturn(admin);
        assertSame(admin, service.getUserDetailById(1L));
    }

}
