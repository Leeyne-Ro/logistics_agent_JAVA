package com.leeyne.logistics.security;

import com.leeyne.logistics.entity.User;
import com.leeyne.logistics.mapper.UserMapper;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
public class SessionAccountValidator {
    private final UserMapper userMapper;

    public SessionAccountValidator(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public boolean isValid(LoginUser loginUser) {
        if (loginUser == null || loginUser.getAuthVersion() == null) return false;

        User account = userMapper.getUserById(loginUser.getId());

        return account != null
                && Boolean.TRUE.equals(account.getEnabled())
                && Objects.equals(account.getAuthVersion(), loginUser.getAuthVersion())
                && Objects.equals(account.getUsername(), loginUser.getUsername())
                && Objects.equals(account.getRole(), loginUser.getRole())
                && Objects.equals(account.getWarehouseId(), loginUser.getWarehouseId());
    }
}

