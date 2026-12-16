package com.youyu.auth.infrastructure.external.adapter;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.exception.RemoteFaultException;
import com.youyu.common.model.Result;
import com.youyu.user.api.client.UserFeignClient;
import com.youyu.user.api.dto.UserLoginInfo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 用户服务适配器
 * 封装对 user-service 的调用：非 2xx / 超时由全局 FeignException 处理器统一转 500，
 * 200 + 业务码原样透传（{@link RemoteFaultException}），不吞成空。
 */
@Slf4j
@Component
public class UserServiceAdapter {

    @Resource
    private UserFeignClient userFeignClient;

    /**
     * 根据用户名查询用户
     * @param username 用户名
     * @param userType 用户类型：1-user, 2-merchant
     * @return 用户登录信息
     */
    public Optional<UserLoginInfo> findByUsername(String username, Integer userType) {
        log.debug("调用 user-service 查询用户，username: {}, userType: {}", username, userType);
        Result<UserLoginInfo> result = userFeignClient.getByUsername(username, userType);
        return unwrapLoginInfo(result);
    }

    /**
     * 根据手机号查询用户
     * @param phone 手机号
     * @param userType 用户类型：1-user, 2-merchant
     * @return 用户登录信息
     */
    public Optional<UserLoginInfo> findByPhone(String phone, Integer userType) {
        log.debug("调用 user-service 查询用户，phone: {}, userType: {}", phone, userType);
        Result<UserLoginInfo> result = userFeignClient.getByPhone(phone, userType);
        return unwrapLoginInfo(result);
    }

    /**
     * 根据邮箱查询用户
     * @param email 邮箱
     * @param userType 用户类型：1-user, 2-merchant
     * @return 用户登录信息
     */
    public Optional<UserLoginInfo> findByEmail(String email, Integer userType) {
        log.debug("调用 user-service 查询用户，email: {}, userType: {}", email, userType);
        Result<UserLoginInfo> result = userFeignClient.getByEmail(email, userType);
        return unwrapLoginInfo(result);
    }

    private static Optional<UserLoginInfo> unwrapLoginInfo(Result<UserLoginInfo> result) {
        if (result == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (result.isSuccess()) {
            return Optional.ofNullable(result.getData());
        }
        // 用户不存在是登录的预期分支，必须返回空；其它业务失败原样透传
        if (GenericErrorCode.RESOURCE_NOT_FOUND.code().equals(result.getCode())) {
            return Optional.empty();
        }
        throw RemoteFaultException.passThrough(result);
    }

    /**
     * 手机号是否已被占用
     * <p>
     * 注册前置校验用：手机号唯一约束在 user-service 的顾客表上，撞库抛的是 SQL 异常，
     * 到出口就变成 500。提前问一句，用户看到的是「手机号已注册」而不是「服务器内部错误」。
     * 并发下仍可能同时通过（两边都新建），那时才由唯一键兜底，属于极少见的接受范围。
     *
     * @param phone    手机号
     * @param userType 用户类型
     * @return true 表示已被占用
     */
    public boolean isPhoneTaken(String phone, Integer userType) {
        Result<Boolean> result = userFeignClient.checkPhone(phone, userType);
        return requireBooleanResult(result);
    }

    /**
     * 邮箱是否已被占用（口径同 {@link #isPhoneTaken}）
     *
     * @param email    邮箱
     * @param userType 用户类型
     * @return true 表示已被占用
     */
    public boolean isEmailTaken(String email, Integer userType) {
        Result<Boolean> result = userFeignClient.checkEmail(email, userType);
        return requireBooleanResult(result);
    }

    private static boolean requireBooleanResult(Result<Boolean> result) {
        if (result == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!result.isSuccess()) {
            throw RemoteFaultException.passThrough(result);
        }
        if (result.getData() == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        return Boolean.TRUE.equals(result.getData());
    }

    /**
     * 创建用户（供注册使用，一次性完成用户资料创建和默认角色分配）
     * <p>
     * 远端失败直接透传下游已渲染文案；成功但缺少 userId 属于下游契约故障，按 500 处理。
     */
    public Long createUser(com.youyu.user.api.dto.CreateUserRequest request) {
        log.debug("调用 user-service 创建用户，username: {}", request.getUsername());
        Result<Long> result = userFeignClient.createUser(request);
        if (result == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!result.isSuccess()) {
            log.warn("创建用户失败，username: {}, code: {}, message: {}", request.getUsername(),
                    result.getCode(), result.getMessage());
            throw RemoteFaultException.passThrough(result);
        }
        if (result.getData() == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        log.debug("创建用户成功，userId: {}", result.getData());
        return result.getData();
    }
}
