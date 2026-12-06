package com.youyu.basics.api.meta;

import com.youyu.basics.api.meta.dto.MetaGetRequest;
import com.youyu.basics.api.meta.dto.MetaValueVO;
import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * meta 配置内部接口契约（服务端实现 + Feign 客户端共用）。
 * <p>
 * <b>业务代码请优先用 {@code basics-sdk} 的 {@code MetaClient}</b>：它带 JVM 本地缓存
 * 与广播失效，能把高频读压到本地；直连本接口每次都是一次跨服务 HTTP，
 * 且不参与缓存广播（多实例下容易读到旧值）。
 * <p>
 * 本接口返回配置原始状态（含禁用）、不做商户回落：{@code merchantId} 由调用方显式给出，
 * {@code 0} 表示平台级配置。
 * <p>
 * 网关不路由 {@code /internal/**}，本接口不参与对外验签链路，也不需要 {@code @Permission}。
 */
@FeignClient(name = "basics-service", contextId = "metaFeignClient", path = MetaFeignClient.PATH,
        url = "${service.url.basics-service:}")
public interface MetaFeignClient {

    /** 内部 meta 接口根路径（Feign 与服务端共用） */
    String PATH = "/internal/meta";

    /** 读取配置 */
    String PATH_GET = "/get";

    /**
     * 读取指定商户的指定类型配置。
     *
     * @param request 商户ID + 配置类型
     * @return 配置值；不存在时 {@code data == null}；已禁用时 {@code data.status=0}，由 SDK 决定是否使用
     */
    @PostMapping(PATH_GET)
    Result<MetaValueVO> get(@RequestBody MetaGetRequest request);
}
