package com.youyu.common.exception;

import com.youyu.common.model.Result;

/**
 * 解包 Feign 返回的 {@link Result}：成功返回 data，失败（200 + 业务码）抛 {@link RemoteFaultException}。
 * 需要按业务码分支（如「查不到当空」）时不要用本类，直接读 {@code result.getCode()}。
 */
public final class RemoteResults {

    private RemoteResults() {
    }

    /**
     * 成功返回 data；非成功抛 {@link RemoteFaultException}；result 为 null 按服务端故障（500）处理。
     */
    public static <T> T unwrap(Result<T> result) {
        if (result == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!result.isSuccess()) {
        throw RemoteFaultException.passThrough(result);
        }
        return result.getData();
    }
}
