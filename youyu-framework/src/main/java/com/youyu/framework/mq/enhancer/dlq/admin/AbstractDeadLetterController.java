package com.youyu.framework.mq.enhancer.dlq.admin;

import com.youyu.auth.api.model.Permission;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterAdminService;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterQuery;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterStats;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterView;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

/**
 * MQ 死信运维接口基类：各服务只需一个 {@code @RestController + @RequestMapping("/mq-dead-letter")} 的子类，
 * 不必再抄一遍路由与鉴权。
 * <p>
 * 放在 framework 而非 auth-sdk：它操作的是 framework 的 {@link DeadLetterAdminService}；
 * 对 {@code auth-api} 的依赖是 provided —— 运行时由使用它的服务通过 auth-sdk 提供。
 * <p>
 * 重放 / 忽略 / 删除属于敏感操作，子类必须实现 {@link #publishAudit} 落入操作日志。
 */
public abstract class AbstractDeadLetterController {

    private final ObjectProvider<DeadLetterAdminService> adminServiceProvider;

    protected AbstractDeadLetterController(ObjectProvider<DeadLetterAdminService> adminServiceProvider) {
        this.adminServiceProvider = adminServiceProvider;
    }

    @GetMapping("/stats")
    @Permission(value = "mqdead:view", userType = UserType.STAFF)
    public Result<DeadLetterStats> stats(ProxyRequest q) {
        assertPlatformStaff(q.getUserInfo());
        return Result.success(service().stats());
    }

    @PostMapping("/page")
    @Permission(value = "mqdead:view", userType = UserType.STAFF)
    public Result<Page<DeadLetterView>> page(ProxyRequest q, @RequestBody DeadLetterQuery query) {
        assertPlatformStaff(q.getUserInfo());
        return Result.success(service().page(query, q.getPage()));
    }

    @GetMapping("/detail")
    @Permission(value = "mqdead:view", userType = UserType.STAFF)
    public Result<DeadLetterView> detail(ProxyRequest q, @RequestParam("id") Long id) {
        assertPlatformStaff(q.getUserInfo());
        return Result.success(service().detail(id));
    }

    /**
     * 单条重放：立即重新投递到原 topic（保留 tag / key）。
     */
    @PostMapping("/replay")
    @Permission(value = "mqdead:retry", userType = UserType.STAFF)
    public Result<Boolean> replay(ProxyRequest q, @RequestParam("id") Long id) {
        assertPlatformStaff(q.getUserInfo());
        boolean success = service().replay(id, q.getUsername());
        if (success) {
            publishAudit("MQ死信重放", Map.of("id", id));
        }
        return Result.success(success);
    }

    /**
     * 批量重放当前服务下所有待处理死信：最多 500 条，默认 100 条。
     */
    @PostMapping("/replay-all")
    @Permission(value = "mqdead:retry", userType = UserType.STAFF)
    public Result<Integer> replayAll(ProxyRequest q,
                                     @RequestParam(value = "limit", required = false) Integer limit) {
        assertPlatformStaff(q.getUserInfo());
        int affected = service().replayPending(limit, q.getUsername());
        if (affected > 0) {
            publishAudit("MQ死信批量重放",
                    Map.of("limit", limit == null ? 100 : limit, "affected", affected));
        }
        return Result.success(affected);
    }

    /**
     * 标记忽略：不再重放，但仍保留记录。
     */
    @PostMapping("/ignore")
    @Permission(value = "mqdead:retry", userType = UserType.STAFF)
    public Result<Integer> ignore(ProxyRequest q, @RequestParam("id") Long id) {
        assertPlatformStaff(q.getUserInfo());
        int affected = service().markIgnored(id);
        if (affected > 0) {
            publishAudit("MQ死信忽略", Map.of("id", id));
        }
        return Result.success(affected);
    }

    /**
     * 删除死信记录。
     */
    @PostMapping("/delete")
    @Permission(value = "mqdead:delete", userType = UserType.STAFF)
    public Result<Integer> delete(ProxyRequest q, @RequestParam("id") Long id) {
        assertPlatformStaff(q.getUserInfo());
        int affected = service().delete(id);
        if (affected > 0) {
            publishAudit("MQ死信删除", Map.of("id", id));
        }
        return Result.success(affected);
    }

    /**
     * 敏感操作成功有影响行数时回调，由子类写入操作日志。
     * <p>
     * 默认空实现：未接入 basics 的服务（如 basics 自身，避免 Feign 自调用）仍可暴露入口。
     */
    protected void publishAudit(String operation, Map<String, Object> params) {
    }

    private DeadLetterAdminService service() {
        DeadLetterAdminService service = adminServiceProvider.getIfAvailable();
        if (service == null) {
            throw new IllegalStateException("MQ 死信运维未启用");
        }
        return service;
    }

    private void assertPlatformStaff(UserInfo userInfo) {
        if (!userInfo.isPlatformStaff()) {
            throw new PermissionException(I18N.msg(BaseI18nKey.DEAD_LETTER_PLATFORM_ONLY));
        }
    }
}
