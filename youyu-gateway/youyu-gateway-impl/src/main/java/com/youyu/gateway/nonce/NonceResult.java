package com.youyu.gateway.nonce;

/**
 * nonce 消费结果三态：仅 {@link #OK} 允许请求继续。
 * <p>
 * 从 {@code ApiSignatureFilter} 的内部枚举提升为公共类型，让「消费 nonce」这件事
 * 从「验签过滤器」里剥离出来，可以按部署形态换实现（Redis / 进程内）。
 */
public enum NonceResult {

    /** 无需消费，或首次消费成功 */
    OK,

    /** nonce 已被使用，判定为重放 */
    DUPLICATE,

    /** nonce 存储不可用，且该请求不允许降级放行 */
    UNAVAILABLE
}
