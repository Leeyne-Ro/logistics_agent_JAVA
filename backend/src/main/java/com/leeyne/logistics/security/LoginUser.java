package com.leeyne.logistics.security;

import com.leeyne.logistics.entity.User;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

public final class LoginUser extends org.springframework.security.core.userdetails.User {

    private static final long serialVersionUID = 1L;

    private final long id;
    private final String role;
    private final Long warehouseId;
    private final Integer authVersion;

    public LoginUser(User account) {
        super(
                account.getUsername(),
                account.getPasswordHash(),
                Boolean.TRUE.equals(account.getEnabled()),
                true,
                true,
                true,
                List.of(new SimpleGrantedAuthority(account.getRole()))
        );

        this.id = account.getId();
        this.role = account.getRole();
        this.warehouseId = account.getWarehouseId();
        this.authVersion = account.getAuthVersion();
    }

    public long getId() {
        return id;
    }

    public String getRole() {
        return role;
    }

    public Long getWarehouseId() {
        return warehouseId;
    }

    public Integer getAuthVersion() {
        return authVersion;
    }
}
