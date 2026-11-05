package com.leeyne.logistics.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

public class CurrentAccountFilter extends OncePerRequestFilter {

    private final SessionAccountValidator validator;
    private final RestAuthenticationEntryPoint entryPoint;

    public CurrentAccountFilter(SessionAccountValidator validator, RestAuthenticationEntryPoint entryPoint) {
        this.validator = validator;
        this.entryPoint = entryPoint;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());

        return "/auth/csrf".equals(path) || "/auth/login".equals(path) || "/auth/logout".equals(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        // 没有已认证身份时，继续交给后面的安全链决定是否允许访问
        if (authentication == null || !authentication.isAuthenticated() || authentication instanceof AnonymousAuthenticationToken) {
            filterChain.doFilter(request, response);
            return;
        }

        // 已有身份且仍有效时放行
        if (authentication.getPrincipal() instanceof LoginUser loginUser && validator.isValid(loginUser)) {
            filterChain.doFilter(request, response);
            return;
        }

        // 否则清理身份、会话失效，并401
        SecurityContextHolder.clearContext();

        HttpSession session = request.getSession(false);
        if (session != null) {
            try {
                session.invalidate();
            } catch (IllegalStateException ignored) {}   // 另一个并发请求可能已经使同一会话失效
        }

        entryPoint.commence(request, response, new InsufficientAuthenticationException("Session is no longer valid"));

    }

}
