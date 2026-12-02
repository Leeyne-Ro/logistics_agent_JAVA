package com.leeyne.logistics.service;

import com.leeyne.logistics.dto.request.LoginRequest;
import com.leeyne.logistics.dto.request.user.PasswordChangeRequest;
import com.leeyne.logistics.entity.User;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.mapper.UserMapper;
import com.leeyne.logistics.security.CurrentAccount;
import com.leeyne.logistics.security.LoginUser;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final CurrentAccount currentAccount;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    public AuthService(AuthenticationManager authenticationManager, CurrentAccount currentAccount, UserMapper userMapper, PasswordEncoder passwordEncoder) {
        this.authenticationManager = authenticationManager;
        this.currentAccount = currentAccount;
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
    }

    public Authentication authenticate(LoginRequest request) {
        var loginToken = UsernamePasswordAuthenticationToken.unauthenticated(request.username(), request.password());

        try {
            return authenticationManager.authenticate(loginToken);
        } catch (AuthenticationException e) {
            throw new BusinessException(ErrorCode.LOGIN_FAILED, e);
        }
    }

    @Transactional
    public void changePassword(PasswordChangeRequest request) {
        LoginUser loginUser = currentAccount.getLoginUser();

        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new BusinessException(ErrorCode.PASSWORD_CONFIRM_MISMATCH);
        }

        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(ErrorCode.PASSWORD_TOO_LONG);
        }

        User user = userMapper.getUserByIdForUpdate(loginUser.getId());

        // 锁当前用户
        if (user == null || !Boolean.TRUE.equals(user.getEnabled()) || !Objects.equals(user.getAuthVersion(), loginUser.getAuthVersion())) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        // 核对旧密码
        if (!passwordEncoder.matches(request.oldPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.PASSWORD_OLD_INCORRECT);
        }

        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.PASSWORD_UNCHANGED);
        }

        String passwordHash = passwordEncoder.encode(request.newPassword());

        int updatedRows = userMapper.updatePassword(user.getId(), passwordHash, user.getVersion());

        if (updatedRows != 1) {
            throw new BusinessException(ErrorCode.DATA_VERSION_CONFLICT);
        }

    }
}
