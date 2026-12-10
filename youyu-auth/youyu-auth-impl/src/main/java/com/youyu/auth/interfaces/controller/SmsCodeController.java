package com.youyu.auth.interfaces.controller;

import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.dto.SendSmsCodeRequest;
import com.youyu.auth.application.service.SmsCodeApplicationService;
import com.youyu.auth.interfaces.vo.SmsCodeSendVO;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 短信验证码接口
 * <p>
 * 单独一个 controller 而不是塞进 {@code AuthController}：那个类的 {@code @RequestMapping} 是
 * {@code /sso}，验证码不属于令牌域，路径也会变成 {@code /sso/sms/send}，和网关的匿名路由对不上。
 */
@Slf4j
@Tag(name = "短信验证码", description = "登录短信验证码下发（Mock 网关）")
@RestController
@RequestMapping("/sms")
public class SmsCodeController {

    @Resource
    private SmsCodeApplicationService smsCodeApplicationService;

    /**
     * 发送登录验证码
     * <p>
     * 匿名可调用（登录前就要发），三层限流在服务里：同 IP 小时窗口 → 同号 60s 冷却 → 同号日限额。
     *
     * @return 多少秒后可以重新发送（前端据此立刻开始倒计时）
     */
    @Operation(summary = "发送登录短信验证码（Mock 网关，验证码只打印在服务端日志）")
    @PostMapping("/send")
    @Permission(Permission.NONE)
    public Result<SmsCodeSendVO> sendSmsCode(ProxyRequest q, @Valid @RequestBody SendSmsCodeRequest request) {
        int resendAfterSeconds = smsCodeApplicationService.sendCode(request.getPhone(), q.getClientIp());
        return Result.success(SmsCodeSendVO.builder().resendAfterSeconds(resendAfterSeconds).build());
    }
}
