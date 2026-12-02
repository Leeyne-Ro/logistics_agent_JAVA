package com.leeyne.logistics.controller;

import com.leeyne.logistics.dto.request.LoginRequest;
import com.leeyne.logistics.dto.request.user.PasswordChangeRequest;
import com.leeyne.logistics.dto.request.user.UserUpdateRequest;
import com.leeyne.logistics.dto.response.CsrfResponse;
import com.leeyne.logistics.dto.response.UserResponse;
import com.leeyne.logistics.exception.BusinessException;
import com.leeyne.logistics.exception.ErrorCode;
import com.leeyne.logistics.security.LoginUser;
import com.leeyne.logistics.service.AuthService;
import com.leeyne.logistics.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@Tag(name = "登录与身份")
@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;
    private final UserService userService;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextRepository securityContextRepository;

    public AuthController(AuthService authService, UserService userService, SessionAuthenticationStrategy sessionAuthenticationStrategy, SecurityContextRepository securityContextRepository) {
        this.authService = authService;
        this.userService = userService;
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
        this.securityContextRepository = securityContextRepository;
    }

    @Operation(summary = "获取CSRF凭证")
    @GetMapping("/csrf")
    public CsrfResponse getCsrf(CsrfToken csrfToken) {
        return new CsrfResponse(csrfToken.getHeaderName(), csrfToken.getParameterName(), csrfToken.getToken());
    }

    @Operation(summary = "登录")
    @PostMapping("/login")
    public UserResponse login(@Valid @RequestBody LoginRequest loginRequest, HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = authService.authenticate(loginRequest);
        sessionAuthenticationStrategy.onAuthentication(authentication, request, response);

        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(authentication);
        SecurityContextHolder.setContext(securityContext);

        securityContextRepository.saveContext(securityContext, request, response);

        LoginUser loginUser = (LoginUser) authentication.getPrincipal();

        return UserResponse.from(userService.getUserDetailById(loginUser.getId()));
    }

    @Operation(summary = "查询当前登录用户")
    @GetMapping("/me")
    public UserResponse getCurrentUser(@AuthenticationPrincipal LoginUser loginUser) {
        if (loginUser == null) {
            throw new BusinessException(ErrorCode.AUTHENTICATION_REQUIRED);
        }

        return UserResponse.from(userService.getUserDetailById(loginUser.getId()));
    }

    @Operation(summary = "修改自己的基本资料")
    @PutMapping("/me")
    public UserResponse updateCurrentUser(@Valid @RequestBody UserUpdateRequest request) {
        return UserResponse.from(userService.updateOwnInfo(request));
    }

    @Operation(summary = "修改自己的密码")
    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody PasswordChangeRequest request) {
        authService.changePassword(request);
    }

}
