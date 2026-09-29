package com.youyu.auth.interfaces.controller;

import com.youyu.auth.api.dto.RegisterRequest;
import com.youyu.auth.api.dto.RegisterResponse;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.service.RegisterApplicationService;
import com.youyu.auth.interfaces.converter.RegisterConverter;
import com.youyu.auth.interfaces.vo.RegisterVO;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/auth")
public class RegisterController {

    @Resource
    private RegisterApplicationService registerApplicationService;

    @PostMapping("/register")
    @Permission(Permission.NONE)
    public Result<RegisterVO> register(@Valid @RequestBody RegisterRequest request) {
        RegisterResponse response = registerApplicationService.register(request);
        RegisterVO vo = RegisterConverter.INSTANCE.toRegisterVO(response);
        return Result.success(vo);
    }
}