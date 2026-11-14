package com.leeyne.logistics.controller;

import com.leeyne.logistics.dto.common.PageResponse;
import com.leeyne.logistics.dto.request.user.UserCreateRequest;
import com.leeyne.logistics.dto.request.user.UserPasswordResetRequest;
import com.leeyne.logistics.dto.request.user.UserStatusUpdateRequest;
import com.leeyne.logistics.dto.request.user.UserUpdateRequest;
import com.leeyne.logistics.dto.response.UserResponse;
import com.leeyne.logistics.entity.User;
import com.leeyne.logistics.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;


@Tag(name = "用户管理")
@RestController
@RequestMapping()
public class UserController {

    public final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @Operation(summary = "查询用户信息")
    @GetMapping("/users/{id}")
    public UserResponse getUserById(@PathVariable("id") Long id){
        return UserResponse.from(userService.getUserDetailById(id));
    }

    @Operation(summary = "分页查询")
    @GetMapping("/users")
    public PageResponse<UserResponse> getUserPage(
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "role", required = false) String role,
            @RequestParam(name = "enabled", required = false) Boolean enabled,
            @RequestParam(name = "warehouseId", required = false) Long warehouseId,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "15") int size
    ) {
        return userService.getUserPage(keyword, role, enabled, warehouseId, page, size);
    }

    @Operation(summary = "新增用户")
    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse createUser(@Valid @RequestBody UserCreateRequest request) {
        User user = userService.createUser(request);
        return UserResponse.from(userService.getUserDetailById(user.getId()));
    }

    @Operation(summary = "修改用户信息")
    @PutMapping("/users/{id}")
    public UserResponse updateUser(@PathVariable Long id, @Valid @RequestBody UserUpdateRequest request) {
        User user = userService.updateUser(id, request);
        return UserResponse.from(userService.getUserDetailById(user.getId()));
    }

    @Operation(summary = "对用户进行启用/停用")
    @PatchMapping("/users/{id}/status")
    public UserResponse updateUserStatus(@PathVariable Long id, @Valid @RequestBody UserStatusUpdateRequest request) {
        User user = userService.updateUserStatus(id, request);
        return UserResponse.from(userService.getUserDetailById(user.getId()));
    }

    @Operation(summary = "管理员重置用户密码")
    @PostMapping("/users/{id}/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@PathVariable("id") Long id, @Valid @RequestBody UserPasswordResetRequest request) {
        userService.resetPassword(id, request);
    }

}
