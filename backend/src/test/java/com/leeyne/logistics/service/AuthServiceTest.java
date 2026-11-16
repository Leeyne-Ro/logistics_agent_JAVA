package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.request.LoginRequest;
import com.leeyne.logistics.dto.request.user.PasswordChangeRequest;
import com.leeyne.logistics.entity.User;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.UserMapper;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.security.LoginUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock AuthenticationManager manager;
    @Mock CurrentAccount current;
    @Mock UserMapper mapper;
    @Mock PasswordEncoder encoder;
    @InjectMocks AuthService service;
    User account;
    private PasswordChangeRequest request() {return new PasswordChangeRequest("old123","new123","new123");}
    @BeforeEach void identity() {
        account=new User(); account.setId(5L); account.setUsername("driver"); account.setRole("driver");
        account.setPasswordHash("stored-hash"); account.setEnabled(true); account.setVersion(3); account.setAuthVersion(2);
        lenient().when(current.getLoginUser()).thenReturn(new LoginUser(account));
    }
    @Test void mismatchStopsBeforeDatabaseAccess() {
        assertEquals(ErrorCode.PASSWORD_CONFIRM_MISMATCH,assertThrows(BusinessException.class,
                ()->service.changePassword(new PasswordChangeRequest("old123","new123","different"))).getCode());
        verifyNoInteractions(mapper,encoder);
    }
    @Test void tooManyUtf8BytesStopBeforeDatabaseAccess() {
        String next="密".repeat(25);
        assertEquals(ErrorCode.PASSWORD_TOO_LONG,assertThrows(BusinessException.class,
                ()->service.changePassword(new PasswordChangeRequest("old123",next,next))).getCode());
        verifyNoInteractions(mapper,encoder);
    }
    @Test void missingAccountIsRejected() {
        assertEquals(ErrorCode.AUTHENTICATION_REQUIRED,assertThrows(BusinessException.class,()->service.changePassword(request())).getCode());
        verifyNoInteractions(encoder);
    }
    @Test void disabledAccountIsRejected() {
        account.setEnabled(false); when(mapper.getUserByIdForUpdate(5L)).thenReturn(account);
        assertEquals(ErrorCode.AUTHENTICATION_REQUIRED,assertThrows(BusinessException.class,()->service.changePassword(request())).getCode());
        verifyNoInteractions(encoder);
    }
    @Test void changedAuthenticationVersionIsRejected() {
        account.setAuthVersion(3); when(mapper.getUserByIdForUpdate(5L)).thenReturn(account);
        assertEquals(ErrorCode.AUTHENTICATION_REQUIRED,assertThrows(BusinessException.class,()->service.changePassword(request())).getCode());
        verifyNoInteractions(encoder);
    }
    @Test void incorrectOldPasswordNeverWrites() {
        when(mapper.getUserByIdForUpdate(5L)).thenReturn(account);
        assertEquals(ErrorCode.PASSWORD_OLD_INCORRECT,assertThrows(BusinessException.class,()->service.changePassword(request())).getCode());
        verify(encoder,never()).encode(anyString()); verify(mapper,never()).updatePassword(anyLong(),anyString(),anyInt());
    }
    @Test void unchangedPasswordNeverWrites() {
        when(mapper.getUserByIdForUpdate(5L)).thenReturn(account);
        when(encoder.matches("old123","stored-hash")).thenReturn(true);
        when(encoder.matches("new123","stored-hash")).thenReturn(true);
        assertEquals(ErrorCode.PASSWORD_UNCHANGED,assertThrows(BusinessException.class,()->service.changePassword(request())).getCode());
        verify(encoder,never()).encode(anyString()); verify(mapper,never()).updatePassword(anyLong(),anyString(),anyInt());
    }
    private void validPasswordChecks() {
        when(mapper.getUserByIdForUpdate(5L)).thenReturn(account);
        when(encoder.matches("old123","stored-hash")).thenReturn(true);
        when(encoder.encode("new123")).thenReturn("new-hash");
    }
    @Test void changeWritesEncodedPasswordAndLockedDatabaseVersion() {
        validPasswordChecks(); when(mapper.updatePassword(5L,"new-hash",3)).thenReturn(1);
        service.changePassword(request());
        var order=inOrder(mapper,encoder);
        order.verify(mapper).getUserByIdForUpdate(5L);
        order.verify(encoder).matches("old123","stored-hash"); order.verify(encoder).matches("new123","stored-hash");
        order.verify(encoder).encode("new123"); order.verify(mapper).updatePassword(5L,"new-hash",3);
    }
    @Test void zeroRowsIsReportedAsVersionConflict() {
        validPasswordChecks();
        assertEquals(ErrorCode.DATA_VERSION_CONFLICT,assertThrows(BusinessException.class,()->service.changePassword(request())).getCode());
    }
    @Test void authenticationFailureBecomesLoginBusinessError() {
        var cause=new BadCredentialsException("test-only"); when(manager.authenticate(any())).thenThrow(cause);
        var error=assertThrows(BusinessException.class,()->service.authenticate(new LoginRequest("driver","wrong")));
        assertEquals(ErrorCode.LOGIN_FAILED,error.getCode()); assertSame(cause,error.getCause());
    }
    @Test void passwordsAreNotLeakedByRequestToString() {
        assertFalse(request().toString().contains("old123")); assertFalse(request().toString().contains("new123"));
    }
}
