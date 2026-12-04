package com.youyu.framework.mq.compensation.admin;

import com.youyu.auth.api.model.Permission;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.mq.compensation.domain.model.CompensationStats;
import com.youyu.framework.mq.compensation.domain.query.CompensationQuery;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

/**
 * MQ 补偿运维接口基类：各服务只需一个 {@code @RestController + @RequestMapping("/mq-compensation")} 的子类，
 * 不必再抄一遍路由与鉴权。
 * <p>
 * 放在 framework 而非 auth-sdk：它操作的是 framework 的 {@link MqCompensationAdminService}；
 * 对 {@code auth-api} 的依赖是 provided —— 运行时由使用它的服务通过 auth-sdk 提供
 * （服务能注册 {@code @Permission} 切面，本来就已引入 auth-sdk）。
 * <p>
 * 重放属于敏感操作，子类必须实现 {@link #publishAudit} 落入操作日志。
 */
public abstract class AbstractMqCompensationController {

    private final ObjectProvider<MqCompensationAdminService> adminServiceProvider;

    protected AbstractMqCompensationController(ObjectProvider<MqCompensationAdminService> adminServiceProvider) {
        this.adminServiceProvider = adminServiceProvider;
    }

    @GetMapping("/stats")
    @Permission(value = "mqcomp:view", userType = UserType.STAFF)
    public Result<CompensationStats> stats(ProxyRequest q) {
        assertPlatformStaff(q.getUserInfo());
        return Result.success(service().stats());
    }

    @PostMapping("/page")
    @Permission(value = "mqcomp:view", userType = UserType.STAFF)
    public Result<Page<CompensationRecordView>> page(ProxyRequest q, @RequestBody CompensationQuery query) {
        assertPlatformStaff(q.getUserInfo());
        return Result.success(service().page(query, q.getPage()));
    }

    @GetMapping("/detail")
    @Permission(value = "mqcomp:view", userType = UserType.STAFF)
    public Result<CompensationRecordView> detail(ProxyRequest q, @RequestParam("id") Long id) {
        assertPlatformStaff(q.getUserInfo());
        return Result.success(service().detail(id));
    }

    /**
     * 单条重放：仅「失败（需人工介入）」的记录会被重置为待处理。
     */
    @PostMapping("/requeue")
    @Permission(value = "mqcomp:retry", userType = UserType.STAFF)
    public Result<Integer> requeue(ProxyRequest q, @RequestParam("id") Long id) {
        assertPlatformStaff(q.getUserInfo());
        int affected = service().requeue(id);
        if (affected > 0) {
            publishAudit("MQ补偿单条重放", Map.of("id", id, "affected", affected));
        }
        return Result.success(affected);
    }

    /**
     * 批量重放：最多 500 条，默认 100 条。
     */
    @PostMapping("/requeue-failed")
    @Permission(value = "mqcomp:retry", userType = UserType.STAFF)
    public Result<Integer> requeueFailed(ProxyRequest q,
                                         @RequestParam(value = "limit", required = false) Integer limit) {
        assertPlatformStaff(q.getUserInfo());
        int affected = service().requeueFailed(limit);
        if (affected > 0) {
            publishAudit("MQ补偿批量重放",
                    Map.of("limit", limit == null ? 100 : limit, "affected", affected));
        }
        return Result.success(affected);
    }

    /**
     * 重放成功有影响行数时回调，由子类写入操作日志。
     * <p>
     * 默认空实现：未接入 basics 的服务（如 basics 自身，避免 Feign 自调用）仍可暴露入口。
     */
    protected void publishAudit(String operation, Map<String, Object> params) {
    }

    private MqCompensationAdminService service() {
        MqCompensationAdminService service = adminServiceProvider.getIfAvailable();
        if (service == null) {
            throw new IllegalStateException("MQ 补偿未启用");
        }
        return service;
    }

    private void assertPlatformStaff(UserInfo userInfo) {
        if (!userInfo.isPlatformStaff()) {
            throw new PermissionException(I18N.msg(BaseI18nKey.MQ_COMPENSATION_PLATFORM_ONLY));
        }
    }
}
