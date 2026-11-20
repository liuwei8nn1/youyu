package com.youyu.auth.api.client;

import com.youyu.auth.api.dto.ResetIdentityPasswordRequest;
import com.youyu.auth.api.dto.UpdateIdentityStatusRequest;
import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 账号类内部接口 Feign 客户端（服务间调用）
 * <p>
 * 只允许 user 服务调用：user 服务先做商户归属校验，再拿 {@code identityId} 过来改状态。
 * auth 侧不对外暴露等价接口，避免「拿到 identityId 就能停用别人账号」。
 */
@FeignClient(name = "auth-service", contextId = "authAccountFeignClient",
        path = "/internal/auth/identity", url = "${service.url.auth-service:}")
public interface AuthAccountFeignClient {

    /**
     * 启用 / 禁用账号，禁用时踢掉全部在线设备
     */
    @PostMapping("/status")
    Result<Void> updateStatus(@RequestBody UpdateIdentityStatusRequest request);

    /**
     * 重置密码（管理员操作，不需要原密码），并踢掉全部在线设备
     */
    @PostMapping("/resetPassword")
    Result<Void> resetPassword(@RequestBody ResetIdentityPasswordRequest request);

    /**
     * 删除身份（创建员工失败时的补偿动作）
     */
    @DeleteMapping("/{identityId}")
    Result<Void> deleteIdentity(@PathVariable("identityId") Long identityId);
}
