package com.youyu.basics.sdk.meta;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.basics.api.meta.MetaCacheConstants;
import com.youyu.basics.api.meta.MetaFeignClient;
import com.youyu.basics.api.meta.MetaType;
import com.youyu.basics.api.meta.dto.MetaGetRequest;
import com.youyu.basics.api.meta.dto.MetaValueVO;
import com.youyu.common.enums.EnableStatus;
import com.youyu.common.model.Result;
import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.framework.cache.sync.core.CacheCleanHandler;
import com.youyu.framework.context.MerchantContextHolder;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/**
 * meta 配置客户端（带 JVM 本地缓存 + 广播失效）。
 * <p>
 * 使用示例：
 * <pre>{@code
 * @Resource
 * private MetaClient metaClient;
 *
 * CustomerServiceConfig config = metaClient.get(MetaType.CUSTOMER_SERVICE);
 * // 平台级配置（merchantId=0）
 * CustomerServiceConfig platformConfig = metaClient.getAsPlatform(MetaType.CUSTOMER_SERVICE);
 * // 平台默认层（merchantId=-1，仅平台默认参数，如 AI 知识库检索调优）
 * KnowledgeRetrieveConfig retrieve = metaClient.getDefault(MetaType.AI_KNOWLEDGE_RETRIEVE);
 * }</pre>
 * <p>
 * <b>返回值的类型</b>：按 {@link MetaType#getValueType()} 反序列化后返回。枚举无法按常量携带
 * 不同的泛型参数，所以这里是「约定类型」：赋值类型必须与枚举声明的值类型一致，
 * 写错会在调用处 {@link ClassCastException}（服务端写入前已按同一类型校验 JSON，
 * 正常不会出现结构不符）。
 * <p>
 * <b>为什么必须开启缓存同步</b>：本地缓存 30 分钟，写入后靠 Redis Stream 广播失效。
 * 关闭广播时多实例会长期读到旧配置，且没有任何报错，所以构造时直接 fail-fast，
 * 不做「降级成短 TTL」之类的静默兜底。
 * <p>
 * <b>缓存策略</b>：存在且启用 / 已禁用都缓存 30 分钟；未配置、远程失败不缓存，下一次重试。
 * 后台启用 / 禁用 / 删除后靠广播清空缓存。
 * <p>
 * <b>失败语义</b>：配置不存在 / 远程调用异常 → 返回 {@code null} 且不缓存；
 * 已禁用 → 返回 {@code null} 但缓存（避免反复回源）；
 * JSON 反序列化失败 → 抛异常（写入前已校验，出现即代码 / 类型漂移，不能静默），
 * 且坏值不会进入本地缓存。
 * <p>
 * <b>缓存清理</b>：本类自己持有 Caffeine 缓存并实现 {@link CacheCleanHandler}——
 * 谁持有缓存谁清理，不再额外拆一个只做转发的处理器。
 */
@Slf4j
public class MetaClient implements CacheCleanHandler {

    private static final Duration CACHE_TTL = Duration.ofMinutes(30);
    private static final int CACHE_MAX_SIZE = 2000;

    private final MetaFeignClient metaFeignClient;

    /** 本地缓存：Key = domain:merchantId:metaType */
    private final Cache<String, MetaValueVO> cache = Caffeine.newBuilder()
            .expireAfterWrite(CACHE_TTL)
            .maximumSize(CACHE_MAX_SIZE)
            .build();

    /**
     * @param cacheSyncEnabled {@code youyu.cache-sync.enabled} 是否为 true；
     *                         为 false 时直接失败，避免多实例长期读旧配置
     */
    public MetaClient(MetaFeignClient metaFeignClient, boolean cacheSyncEnabled) {
        if (!cacheSyncEnabled) {
            throw new IllegalStateException(
                    "MetaClient 依赖缓存广播失效，必须开启 youyu.cache-sync.enabled=true。"
                            + "关闭后多实例会持续读到旧配置（最长 30 分钟），因此这里直接失败而不是静默降级。");
        }
        this.metaFeignClient = metaFeignClient;
    }

    /**
     * 读取当前商户的配置。
     * <p>
     * 顾客 / 异步线程没有商户归属时会直接抛异常：这类场景必须显式用
     * {@link #get(Long, MetaType)}（按业务得到的商户号）或 {@link #getAsPlatform(MetaType)}。
     *
     * @param type 配置类型
     * @return 配置值；不存在或已禁用时为 {@code null}
     */
    @Nullable
    public <T> T get(MetaType type) {
        Objects.requireNonNull(type, "type");
        Long merchantId = MerchantContextHolder.currentMerchantId();
        if (merchantId == null) {
            throw new IllegalStateException(
                    "当前线程没有商户归属，无法读取 meta 配置（" + type.name() + "）。"
                            + "请改用 get(merchantId, type)；平台级配置用 getAsPlatform(type)。");
        }
        return get(merchantId, type);
    }

    /**
     * 读取平台级配置（{@code merchantId = 0}）。
     */
    @Nullable
    public <T> T getAsPlatform(MetaType type) {
        return get(MerchantContextHolder.PLATFORM_MERCHANT_ID, type);
    }

    /**
     * 读取平台默认层配置（{@code merchantId = -1}，仅平台默认值本身，不读商户 / 平台自营覆盖）。
     * <p>
     * 只给「平台级默认参数」使用（如 AI 知识库检索调优）；普通业务配置读取用
     * {@link #get(MetaType)} 或 {@link #getAsPlatform(MetaType)}。
     */
    @Nullable
    public <T> T getDefault(MetaType type) {
        return get(MetaType.DEFAULT_MERCHANT_ID, type);
    }

    /**
     * 读取指定商户的配置（显式商户号，不依赖当前线程上下文）。
     *
     * @param merchantId 商户ID（0=平台）
     * @param type       配置类型
     * @return 配置值；不存在或已禁用时为 {@code null}
     */
    @Nullable
    public <T> T get(Long merchantId, MetaType type) {
        Objects.requireNonNull(merchantId, "merchantId");
        Objects.requireNonNull(type, "type");
        String cacheKey = type.cacheKey(merchantId);

        MetaValueVO cached = cache.getIfPresent(cacheKey);
        if (cached != null) {
            return EnableStatus.isEnabled(cached.getStatus()) ? deserialize(type, cached) : null;
        }

        MetaValueVO remote = load(merchantId, type);
        if (remote == null) {
            // 未配置 / 远程失败：不缓存，下一次重试
            return null;
        }
        if (!EnableStatus.isEnabled(remote.getStatus())) {
            // 已禁用：缓存起来，避免反复回源；启用后靠广播清除
            cache.put(cacheKey, remote);
            return null;
        }
        // 先反序列化成功再写缓存：避免类型漂移时把坏值缓存 30 分钟
        T value = deserialize(type, remote);
        cache.put(cacheKey, remote);
        return value;
    }

    // ==================== 缓存清理（谁持有缓存谁清理） ====================

    @Override
    public String supportType() {
        return MetaCacheConstants.TYPE;
    }

    @Override
    public String supportSubType() {
        return MetaCacheConstants.SUB_TYPE;
    }

    @Override
    public void cacheSync(String type, String subType, String cacheKey, Map<String, String> metadata) {
        cache.invalidateAll();
    }

    @Nullable
    private MetaValueVO load(Long merchantId, MetaType type) {
        MetaGetRequest request = new MetaGetRequest();
        request.setMerchantId(merchantId);
        request.setMetaType(type.getValue());
        try {
            Result<MetaValueVO> result = metaFeignClient.get(request);
            if (result == null || !result.isSuccess()) {
                log.error("[meta] 读取失败: merchantId={}, type={}, result={}", merchantId, type.name(), result);
                return null;
            }
            return result.getData();
        } catch (Exception e) {
            // 不写缓存：basics 短暂不可用时，恢复后下一次应能立即拿到配置
            log.error("[meta] 读取异常: merchantId={}, type={}", merchantId, type.name(), e);
            return null;
        }
    }

    @Nullable
    @SuppressWarnings("unchecked")
    private <T> T deserialize(MetaType type, MetaValueVO value) {
        String json = value.getValue();
        if (json == null) {
            return null;
        }
        try {
            return (T) JacksonJsonUtil.fromJson(json, type.getValueType());
        } catch (RuntimeException e) {
            throw new IllegalStateException("meta 配置反序列化失败: type=" + type.name(), e);
        }
    }
}
