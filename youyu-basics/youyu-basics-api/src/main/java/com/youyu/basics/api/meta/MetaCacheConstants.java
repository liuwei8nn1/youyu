package com.youyu.basics.api.meta;

/**
 * meta 配置缓存广播常量（服务端与 SDK 共用，避免两侧字符串漂移）。
 */
public final class MetaCacheConstants {

    /** 缓存同步消息 type */
    public static final String TYPE = "meta";

    /** 缓存同步消息 subType（一次写入清空本机全部 meta 缓存，粒度粗但不会漏） */
    public static final String SUB_TYPE = "all";

    /** 全量清理的 cacheKey 占位 */
    public static final String ALL_KEY = "";

    private MetaCacheConstants() {
    }
}
