package com.youyu.auth.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
import org.springframework.web.bind.annotation.RestController;

/**
 * 注册接口
 * <p>
 * <b>没有类级 {@code @RequestMapping}</b>：网关路由 {@code Path=/api/auth/register} +
 * {@code StripPrefix=2} 会剥掉 {@code /api/auth}，下游收到的路径就是 {@code /register}。
 * 若类级再写一层 {@code /auth}，下游端点会变成 {@code /auth/register}，与网关不匹配（404）。
 * 服务标识层由网关负责，Controller 只声明业务层。
 */
@Slf4j
@Tag(name = "注册", description = "注册接口")
@RestController
public class RegisterController {

    @Resource
    private RegisterApplicationService registerApplicationService;

    @Operation(summary = "用户注册")
    @PostMapping("/register")
    @Permission(Permission.NONE)
    public Result<RegisterVO> register(@Valid @RequestBody RegisterRequest request) {
        RegisterResponse response = registerApplicationService.register(request);
        RegisterVO vo = RegisterConverter.INSTANCE.toRegisterVO(response);
        return Result.success(vo);
    }
}