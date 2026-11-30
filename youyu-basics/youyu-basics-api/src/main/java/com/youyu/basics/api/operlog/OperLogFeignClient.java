package com.youyu.basics.api.operlog;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 操作日志 Feign 客户端（服务间调用）。
 * <p>
 * <b>怎么用</b>：需要写审计的服务，在启动类的 {@code @EnableFeignClients(clients = ...)}
 * 里加上本类即可（SDK 只提供 {@code OperLogPublisher}，不替你注册客户端——
 * 注册这件事本来就该由服务自己声明，少一层隐式行为）。
 * <p>
 * 没声明也不会启动失败：{@code OperLogPublisher} 取不到实现就降级，
 * 写入时只留一条应用日志，不落 {@code yy_oper_log}。
 * <p>
 * 超时由 {@link OperLogFeignConfiguration} 随客户端下发（1s / 3s），
 * 需要调整仍可用 {@code spring.cloud.openfeign.client.config.operLogFeignClient.*} 覆盖。
 * <p>
 * {@code path} 统一取 {@link OperLogServiceApi#PATH}，与服务端 Controller 共用常量。
 * <p>
 * 服务名与直连地址属于「客户端怎么找到服务」的传输细节，放在本类而不是契约接口
 * {@link OperLogServiceApi}：服务端只关心路径与签名，不感知生产端的路由方式。
 * <p>
 * 隔离靠网关不路由 {@code /internal/**}，因此服务端不加 {@code @Permission}。
 */
@FeignClient(name = OperLogFeignClient.SERVICE_NAME, contextId = "operLogFeignClient",
        path = OperLogServiceApi.PATH, url = OperLogFeignClient.SERVICE_URL_PLACEHOLDER,
        configuration = OperLogFeignConfiguration.class)
public interface OperLogFeignClient extends OperLogServiceApi {

    /** basics 服务名（服务发现兜底用；正常情况下走下面的直连地址） */
    String SERVICE_NAME = "basics-service";

    /** basics 直连地址属性名（未配置则回退服务发现） */
    String SERVICE_URL_PROPERTY = "service.url.basics-service";

    /** 直连地址占位符（供 Feign 注解使用；SDK 自动配置直接读上面的属性名） */
    String SERVICE_URL_PLACEHOLDER = "${" + SERVICE_URL_PROPERTY + ":}";

    @Override
    @PostMapping
    Result<Boolean> record(@RequestBody OperLogMessage message);
}
