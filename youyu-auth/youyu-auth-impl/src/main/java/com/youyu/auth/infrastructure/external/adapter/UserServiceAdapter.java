package com.youyu.auth.infrastructure.external.adapter;

import com.youyu.common.model.Result;
import com.youyu.user.api.client.UserFeignClient;
import com.youyu.user.api.dto.UserLoginInfo;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 用户服务适配器
 * 封装对 user-service 的调用，提供统一的异常处理(以及熔断、限流等等)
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
        try {
            log.debug("调用 user-service 查询用户，username: {}, userType: {}", username, userType);
            
            Result<UserLoginInfo> result = userFeignClient.getByUsername(username, userType);
            
            if (result != null && result.isSuccess() && result.getData() != null) {
                log.debug("查询用户成功，username: {}", username);
                return Optional.of(result.getData());
            } else {
                log.warn("查询用户失败，username: {}, userType: {}, message: {}", username, userType,
                        result != null ? result.getMessage() : "null");
                return Optional.empty();
            }
        } catch (Exception e) {
            log.error("调用 user-service 查询用户异常，username: {}, userType: {}", username, userType, e);
            // 技术异常：不国际化、不在抛出线程拼文案，响应仍是固定的 500 文案
            throw new IllegalStateException("调用 user-service 查询用户失败: username=" + username + ", userType=" + userType, e);
        }
    }

    /**
     * 根据手机号查询用户
     * @param phone 手机号
     * @param userType 用户类型：1-user, 2-merchant
     * @return 用户登录信息
     */
    public Optional<UserLoginInfo> findByPhone(String phone, Integer userType) {
        try {
            log.debug("调用 user-service 查询用户，phone: {}, userType: {}", phone, userType);
            
            Result<UserLoginInfo> result = userFeignClient.getByPhone(phone, userType);
            
            if (result != null && result.isSuccess() && result.getData() != null) {
                log.debug("查询用户成功，phone: {}", phone);
                return Optional.of(result.getData());
            } else {
                log.warn("查询用户失败，phone: {}, userType: {}, message: {}", phone, userType,
                        result != null ? result.getMessage() : "null");
                return Optional.empty();
            }
        } catch (Exception e) {
            log.error("调用 user-service 查询用户异常，phone: {}, userType: {}", phone, userType, e);
            throw new IllegalStateException("调用 user-service 查询用户失败: phone=" + phone + ", userType=" + userType, e);
        }
    }

    /**
     * 根据邮箱查询用户
     * @param email 邮箱
     * @param userType 用户类型：1-user, 2-merchant
     * @return 用户登录信息
     */
    public Optional<UserLoginInfo> findByEmail(String email, Integer userType) {
        try {
            log.debug("调用 user-service 查询用户，email: {}, userType: {}", email, userType);
            
            Result<UserLoginInfo> result = userFeignClient.getByEmail(email, userType);
            
            if (result != null && result.isSuccess() && result.getData() != null) {
                log.debug("查询用户成功，email: {}", email);
                return Optional.of(result.getData());
            } else {
                log.warn("查询用户失败，email: {}, userType: {}, message: {}", email, userType,
                        result != null ? result.getMessage() : "null");
                return Optional.empty();
            }
        } catch (Exception e) {
            log.error("调用 user-service 查询用户异常，email: {}, userType: {}", email, userType, e);
            throw new IllegalStateException("调用 user-service 查询用户失败: email=" + email + ", userType=" + userType, e);
        }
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
        try {
            Result<Boolean> result = userFeignClient.checkPhone(phone, userType);
            return result != null && result.isSuccess() && Boolean.TRUE.equals(result.getData());
        } catch (Exception e) {
            log.error("调用 user-service 检查手机号异常，phone: {}", phone, e);
            throw new IllegalStateException("调用 user-service 检查手机号失败", e);
        }
    }

    /**
     * 邮箱是否已被占用（口径同 {@link #isPhoneTaken}）
     *
     * @param email    邮箱
     * @param userType 用户类型
     * @return true 表示已被占用
     */
    public boolean isEmailTaken(String email, Integer userType) {
        try {
            Result<Boolean> result = userFeignClient.checkEmail(email, userType);
            return result != null && result.isSuccess() && Boolean.TRUE.equals(result.getData());
        } catch (Exception e) {
            log.error("调用 user-service 检查邮箱异常，email: {}", email, e);
            throw new IllegalStateException("调用 user-service 检查邮箱失败", e);
        }
    }

    /**
     * 创建用户（供注册使用，一次性完成用户资料创建和默认角色分配）
     * <p>
     * 远端拒绝与远端不可达要分开报：两者都落 500，但日志里必须能看出是「契约/数据问题」还是「依赖挂了」。
     * 远端失败<b>不</b>在这里拼用户文案 —— 文案只在出口解析一次，这里拼出来的译文会跟着本线程的 Locale 走。
     */
    public Long createUser(com.youyu.user.api.dto.CreateUserRequest request) {
        Result<Long> result;
        try {
            log.debug("调用 user-service 创建用户，username: {}", request.getUsername());
            result = userFeignClient.createUser(request);
        } catch (Exception e) {
            log.error("调用 user-service 创建用户异常，username: {}", request.getUsername(), e);
            throw new IllegalStateException("调用 user-service 创建用户失败: username=" + request.getUsername(), e);
        }
        if (result != null && result.isSuccess() && result.getData() != null) {
            log.debug("创建用户成功，userId: {}", result.getData());
            return result.getData();
        }
        // 远端已经给出结论（用户名重复 / 校验拒绝 / 内部错误），别被 catch 再包一层：那会把 code 和原因都丢掉
        log.warn("创建用户失败，username: {}, code: {}, message: {}", request.getUsername(),
                result != null ? result.getCode() : null, result != null ? result.getMessage() : null);
        throw new IllegalStateException("user-service 拒绝创建用户: username=" + request.getUsername()
                + ", code=" + (result != null ? result.getCode() : null));
    }
}