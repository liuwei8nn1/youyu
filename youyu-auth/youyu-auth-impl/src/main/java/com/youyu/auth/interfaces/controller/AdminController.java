package com.youyu.auth.interfaces.controller;

import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.dto.DisableUserRequest;
import com.youyu.auth.application.dto.EnableUserRequest;
import com.youyu.auth.application.service.AdminUserService;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/admin")
public class AdminController {

    @Resource
    private AdminUserService adminUserService;

    @PostMapping("disableUser")
    @Permission(Permission.STAFF)
    public Result<Void> disableUser(@Valid @RequestBody DisableUserRequest request) {
        adminUserService.disableUser(request.getUserId(), request.getUserType(), request.getReason());
        return Result.success();
    }

    @PostMapping("enableUser")
    @Permission(Permission.STAFF)
    public Result<Void> enableUser(@Valid @RequestBody EnableUserRequest request) {
        adminUserService.enableUser(request.getUserId(), request.getUserType());
        return Result.success();
    }

    @PutMapping("updateLoginMode")
    @Permission(Permission.STAFF)
    public Result<Void> updateLoginMode(@RequestParam(value = "mode") String mode) {
        adminUserService.updateGlobalLoginMode(mode);
        return Result.success();
    }
}