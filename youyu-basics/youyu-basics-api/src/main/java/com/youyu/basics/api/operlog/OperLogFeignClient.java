package com.youyu.basics.api.operlog;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 操作日志 Feign 客户端（服务间调用）。
 * <p>
 * 由 {@code youyu-basics-sdk} 的自动配置通过 {@code FeignClientBuilder} 自动注册，
 * 业务服务无需在 {@code @EnableFeignClients} 中显式声明——
 * 审计是横切能力，不应要求每个服务改启动类。
 * <p>
 * 如业务侧已显式声明本客户端，SDK 自动配置会让位（{@code @ConditionalOnMissingBean}）；
 * 此时 SDK 落下的默认超时也不会生效，需要自行配置。
 * <p>
 * <b>注意注解与本类的生效关系</b>：默认路径下客户端由 basics-sdk 的
 * {@code FeignClientBuilder} 编程式构建，注解上的 {@code path} / {@code url} 只在本类
 * 被业务自行 {@code @EnableFeignClients} 扫描时生效；两处值必须一致，
 * 因此 {@code path} 统一取 {@link OperLogServiceApi#PATH}。
 * <p>
 * 服务名与直连地址属于「客户端怎么找到服务」的传输细节，放在本类而不是契约接口
 * {@link OperLogServiceApi}：服务端只关心路径与签名，不感知生产端的路由方式。
 * <p>
 * 隔离靠网关不路由 {@code /internal/**}，因此服务端不加 {@code @Permission}。
 */
@FeignClient(name = OperLogFeignClient.SERVICE_NAME, contextId = "operLogFeignClient",
        path = OperLogServiceApi.PATH, url = OperLogFeignClient.SERVICE_URL_PLACEHOLDER)
public interface OperLogFeignClient extends OperLogServiceApi {

    /** basics 服务名（服务发现用，Feign 注解与 SDK 自动配置共用） */
    String SERVICE_NAME = "basics-service";

    /** basics 直连地址属性名（未配置则回退服务发现） */
    String SERVICE_URL_PROPERTY = "service.url.basics-service";

    /** 直连地址占位符（供 Feign 注解使用；SDK 自动配置直接读上面的属性名） */
    String SERVICE_URL_PLACEHOLDER = "${" + SERVICE_URL_PROPERTY + ":}";

    @Override
    @PostMapping
    Result<Boolean> record(@RequestBody OperLogMessage message);
}
