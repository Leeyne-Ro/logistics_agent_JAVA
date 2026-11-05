package com.leeyne.logistics.security;

import com.leeyne.logistics.entity.User;
import com.leeyne.logistics.mapper.UserMapper;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {

    private final UserMapper userMapper;

    public DatabaseUserDetailsService(UserMapper userMapper) {
        this.userMapper = userMapper;
    }
    
    @Override
    public UserDetails loadUserByUsername(String username) {

        String normalizedUsername = username == null ? "" : username.strip().toLowerCase(Locale.ROOT);

        User account = userMapper.getUserByUsername(normalizedUsername);
        if (account == null) {
            throw new UsernameNotFoundException("User not found");
        }

        return new LoginUser(account);
    }
}
