package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.request.task.TaskReadyRequest;
import com.leeyne.logistics.entity.Task;
import com.leeyne.logistics.entity.User;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.OperationLogMapper;
import com.leeyne.logistics.mapper.StoreMapper;
import com.leeyne.logistics.mapper.TaskMapper;
import com.leeyne.logistics.mapper.WarehouseMapper;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.security.LoginUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {
    @Mock TaskMapper taskMapper;
    @Mock CurrentAccount currentAccount;
    @Mock WarehouseMapper warehouseMapper;
    @Mock StoreMapper storeMapper;
    @Mock OperationLogMapper operationLogMapper;
    @InjectMocks TaskService service;

    @Test
    void roleWithoutWarehouseScopeCannotReadThroughService() {
        when(currentAccount.getLoginUser()).thenReturn(dispatcher(null));
        when(taskMapper.getTaskById(11L)).thenReturn(task(7L));
        var error = assertThrows(BusinessException.class, () -> service.getTask(11L));
        assertEquals(ErrorCode.ACCESS_DENIED, error.getCode());
    }

    @Test
    void staleReadyRequestNeverAttemptsStateUpdateOrAudit() {
        when(currentAccount.getLoginUser()).thenReturn(dispatcher(7L));
        when(taskMapper.getTaskById(11L)).thenReturn(task(7L));

        var error = assertThrows(BusinessException.class,
                () -> service.markReady(11L, new TaskReadyRequest(1)));
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT, error.getCode());
        verify(taskMapper).getTaskById(11L);
        verifyNoMoreInteractions(taskMapper);
        verifyNoInteractions(operationLogMapper);
    }

    @Test
    void plannedTaskIsRejectedBeforeDeleteOrAudit() {
        when(currentAccount.getLoginUser()).thenReturn(dispatcher(7L));
        var planned = task(7L);
        planned.setPlanningSubmitted(true);
        when(taskMapper.getTaskById(11L)).thenReturn(planned);

        var error = assertThrows(BusinessException.class, () -> service.deleteTask(11L, 2));
        assertEquals(ErrorCode.TASK_CANNOT_DELETE, error.getCode());
        verify(taskMapper).getTaskById(11L);
        verifyNoMoreInteractions(taskMapper);
        verifyNoInteractions(operationLogMapper);
    }

    private static Task task(Long warehouseId) {
        Task task = new Task();
        task.setId(11L);
        task.setWarehouseId(warehouseId);
        task.setStatus("pending_ready");
        task.setPlanningSubmitted(false);
        task.setVersion(2);
        return task;
    }

    private static LoginUser dispatcher(Long warehouseId) {
        User user = new User();
        user.setId(21L);
        user.setUsername("dispatcher");
        user.setPasswordHash("test-only");
        user.setEnabled(true);
        user.setRole("dispatcher");
        user.setWarehouseId(warehouseId);
        user.setAuthVersion(1);
        return new LoginUser(user);
    }
}
