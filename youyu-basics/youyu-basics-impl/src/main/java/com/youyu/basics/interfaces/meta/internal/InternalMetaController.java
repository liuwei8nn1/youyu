package com.youyu.basics.interfaces.meta.internal;

import com.youyu.basics.api.meta.MetaFeignClient;
import com.youyu.basics.api.meta.dto.MetaGetRequest;
import com.youyu.basics.api.meta.dto.MetaValueVO;
import com.youyu.basics.application.meta.service.MetaApplicationService;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * meta 配置内部接口（仅服务间调用）。
 * <p>
 * 实现 {@link MetaFeignClient}：Feign 契约与服务端实现绑定在同一个接口上，方法签名由编译期保证一致。
 * <p>
 * <b>不要加 {@code @Permission}</b>：Feign 调用不带登录上下文，加上必然 403；
 * 隔离靠网关不路由 {@code /internal/**}。
 * <p>
 * 业务侧请优先用 {@code basics-sdk} 的 {@code MetaClient}（带本地缓存与广播失效），
 * 直连本接口不参与缓存同步。
 */
@RestController
@RequestMapping(MetaFeignClient.PATH)
public class InternalMetaController implements MetaFeignClient {

    @Resource
    private MetaApplicationService metaApplicationService;

    @Override
    @PostMapping(MetaFeignClient.PATH_GET)
    public Result<MetaValueVO> get(@RequestBody MetaGetRequest request) {
        return Result.success(metaApplicationService.get(request.getMerchantId(), request.getMetaType()));
    }
}
