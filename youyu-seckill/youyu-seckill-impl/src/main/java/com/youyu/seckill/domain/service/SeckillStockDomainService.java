package com.youyu.seckill.domain.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.seckill.api.constant.SeckillErrorCode;
import com.youyu.seckill.api.constant.SeckillI18nKey;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import com.alibaba.fastjson2.JSON;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.framework.cache.redis.RedisUtil;
import com.youyu.framework.cache.sync.core.CacheCleanHandler;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.seckill.domain.key.SeckillRedisKey;
import com.youyu.seckill.domain.model.SeckillActivity;
import com.youyu.seckill.domain.repository.SeckillActivityRepository;
import com.youyu.seckill.infrastructure.metrics.SeckillDeductMetrics;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import jakarta.annotation.Resource;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 秒杀库存领域服务（领域层）
 * <p>
 * 职责：
 * 1. 使用 Lua 脚本保证库存扣减的原子性（防超卖）
 * 2. 提供库存查询和回滚能力
 * 3. 管理用户购买记录
 * 4. 管理活动快照缓存（本方法就是 {@link CacheCleanHandler}：谁持有本地缓存，
 *    谁负责清理，不额外拆一个只做转发的监听器）
 */
@Slf4j
@Service
public class SeckillStockDomainService implements CacheCleanHandler {

    /** 缓存同步：类型（与 CacheCleanHandler 约定） */
    public static final String CACHE_SYNC_TYPE = "seckill";
    /** 缓存同步：子类型 */
    public static final String CACHE_SYNC_SUB_TYPE = "activity";

    @Resource
    private SeckillActivityRepository activityRepository;

    /**
     * Lua 扣减结果指标：{@code result} 取值固定，三个 Counter 在指标组件初始化时注册成字段，
     * 扣减路径上零查找、零分配。
     */
    @Resource
    private SeckillDeductMetrics deductMetrics;

    /**
     * 缓存同步发布器；未开启 {@code youyu.cache-sync.enabled} 时为空
     * <p>
     * 单实例部署不需要广播，所以这里用 ObjectProvider 而不是强依赖，
     * 避免开关没开时启动失败。
     */
    @Resource
    private ObjectProvider<CacheSyncPublisher> cacheSyncPublisherProvider;
    /**
     * 本地缓存，用于缓存秒杀活动信息
     * 过期时间：10分钟
     * 最大容量：1000
     */
    private final Cache<Long, SeckillActivity> activityLocalCache = Caffeine.newBuilder()
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .maximumSize(1000)
            .build();

    /**
     * 本地缓存，用于用户频率限制（第1层快速拦截）
     * 过期时间：5秒
     * 最大容量：100000（支持1000个商品 × 100个并发用户）
     * <p>
     * 内存优化策略：
     * - Key使用短前缀 "f:" 代替 "seckill:freq:"
     * - Value使用 Byte 代替 Boolean
     * - 单条记录约120字节，10万条约12MB
     * - 5秒自动过期，不会累积
     */
    private final Cache<String, Byte> userFrequencyLocalCache = Caffeine.newBuilder()
            .expireAfterWrite(5, TimeUnit.SECONDS)
            .maximumSize(100000)
            .build();

    /**
     * 库存扣减和用户购买记录 Lua 脚本（原子操作）
     * <p>
     * 脚本逻辑：
     * 1. 检查库存是否充足
     * 2. 检查用户购买是否超过限制
     * 3. 如果都满足，则扣减库存并记录用户购买数量
     * 4. 返回剩余库存
     * <p>
     * KEYS[1]: 库存 Key
     * KEYS[2]: 用户购买记录 Key
     * ARGV[1]: 扣减数量
     * ARGV[2]: 用户限购数量
     * ARGV[3]: 限购记录 TTL（秒）
     */
    private static final String DEDUCT_STOCK_AND_RECORD_PURCHASE_LUA_SCRIPT = """
            local stockKey = KEYS[1]
            local userKey = KEYS[2]
            local quantity = tonumber(ARGV[1])
            local limit = tonumber(ARGV[2])
            local limitTtl = tonumber(ARGV[3])
            
            -- 检查库存
            local currentStock = tonumber(redis.call('GET', stockKey) or '0')
            if currentStock < quantity then
                return -1
            end
            
            -- 检查用户购买数量
            local purchased = tonumber(redis.call('GET', userKey) or '0')
            if purchased + quantity > limit then
                return -2
            end
            
            -- 扣减库存
            redis.call('DECRBY', stockKey, quantity)
            
            -- 记录用户购买数量
            redis.call('INCRBY', userKey, quantity)
            
            -- 限购记录必须活到活动结束之后（固定 24h 会让跨天活动重置限购）
            redis.call('EXPIRE', userKey, limitTtl)
            
            return currentStock - quantity
            """;

    /**
     * 原子扣减库存和记录用户购买（使用 Lua 脚本防超卖）
     * <p>
     * 核心优势：
     * - Lua 脚本在 Redis 中原子执行，避免并发竞争
     * - 检查和扣减在同一事务中，不会出现超卖
     * - 一次IO操作完成库存扣减和用户购买记录，提高性能
     * - 性能极高，支持高并发场景
     *
     * @param productId 商品ID
     * @param userId    用户ID
     * @param quantity  扣减数量
     * @param limit     用户限购数量
     * @param limitTtlSeconds 限购记录 TTL（秒），取活动结束时间 + 24h
     * @return 剩余库存
     * @throws com.youyu.common.exception.BusinessFaultException 库存不足或超过限购
     */
    public Long deductStockAndRecordPurchase(Long productId, Long userId, Integer quantity,
                                             Integer limit, long limitTtlSeconds) {
        log.info("开始扣减秒杀库存并记录购买，productId: {}, userId: {}, quantity: {}, limitTtl: {}",
                productId, userId, quantity, limitTtlSeconds);

        String stockKey = SeckillRedisKey.calcStockKey(productId);
        String userKey = SeckillRedisKey.calcUserLimitKey(userId, productId);
        List<String> keys = List.of(stockKey, userKey);
        List<String> args = List.of(quantity.toString(), limit.toString(), Long.toString(limitTtlSeconds));

        Long remainingStock = RedisUtil.executeLuaScript(
                DEDUCT_STOCK_AND_RECORD_PURCHASE_LUA_SCRIPT,
                keys,
                args,
                Long.class
        );

        if (remainingStock == null || remainingStock == -1) {
            deductMetrics.deductNoStock();
            log.warn("秒杀库存不足，productId: {}, userId: {}", productId, userId);
            throw BusinessFaultException.withKey(GenericErrorCode.STOCK_INSUFFICIENT, SeckillI18nKey.SECKILL_STOCK_INSUFFICIENT);
        }

        if (remainingStock == -2) {
            deductMetrics.deductOverLimit();
            log.warn("用户已达限购数量，productId: {}, userId: {}, limit: {}", productId, userId, limit);
            throw BusinessFaultException.of(SeckillErrorCode.SECKILL_LIMIT_EXCEEDED);
        }

        deductMetrics.deductOk();
        log.info("秒杀库存扣减和购买记录成功，productId: {}, userId: {}, remainingStock: {}", productId, userId, remainingStock);
        return remainingStock;
    }

    /**
     * 回滚库存和用户购买数量（补偿机制，使用管道保证原子性）
     * <p>
     * 适用场景：MQ 发送失败时，需要同时恢复已扣减的库存和用户限购数量
     */
    public void rollbackStockAndPurchase(Long productId, Long userId, Integer quantity) {
        log.info("开始回滚库存和用户购买数量，productId: {}, userId: {}, quantity: {}", productId, userId, quantity);
        String stockKey = SeckillRedisKey.calcStockKey(productId);
        String userKey = SeckillRedisKey.calcUserLimitKey(userId, productId);
        RedisUtil.execInPipeline(redisOps -> {
            redisOps.opsForValue().increment(stockKey, quantity);
            redisOps.opsForValue().decrement(userKey, quantity);
        });
        log.info("库存和用户购买数量回滚成功，productId: {}, userId: {}, quantity: {}", productId, userId, quantity);
    }

    /**
     * 回滚库存扣减（补偿机制）
     * <p>
     * 适用场景：订单创建失败时，需要恢复已扣减的库存
     *
     * @param productId 商品ID
     * @param quantity  回滚数量
     */
    public void rollbackStock(Long productId, Integer quantity) {
        log.info("开始回滚秒杀库存，productId: {}, quantity: {}", productId, quantity);
        String stockKey = SeckillRedisKey.calcStockKey(productId);
        RedisUtil.opsForValue().increment(stockKey, quantity);
        log.info("秒杀库存回滚成功，productId: {}, quantity: {}", productId, quantity);
    }

    /**
     * 查询商品库存
     *
     * @param productId 商品ID
     * @return 当前库存数量
     */
    public Long getStock(Long productId) {
        String stockKey = SeckillRedisKey.calcStockKey(productId);
        String stock = RedisUtil.opsForValue().get(stockKey);
        return stock != null ? Long.parseLong(stock) : 0L;
    }

    /**
     * 批量查询商品库存（一次 MGET）
     * <p>
     * 列表页逐条 {@link #getStock} 会放大 Redis 往返（一页 20 条就是 20 次 RTT）。
     * MGET 在 Redis 侧一次取完，返回顺序与传入 key 顺序一致；
     * 不存在的 Key（活动未预热）不放入结果，由调用方按活动配置库存兜底展示。
     *
     * @param productIds 商品ID集合
     * @return productId → 剩余库存；入参为空时返回空 Map
     */
    public Map<Long, Long> getStocks(Collection<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        // LinkedHashMap 保序：MGET 的返回值按 key 顺序对齐，回填时不能再乱序
        Map<String, Long> productIdByKey = new LinkedHashMap<>();
        for (Long productId : productIds) {
            if (productId != null) {
                productIdByKey.putIfAbsent(SeckillRedisKey.calcStockKey(productId), productId);
            }
        }
        if (productIdByKey.isEmpty()) {
            return Map.of();
        }

        List<String> values = RedisUtil.multiGet(RedisUtil.template(), productIdByKey.keySet());
        Map<Long, Long> stocks = new HashMap<>(productIdByKey.size());
        int index = 0;
        for (Long productId : productIdByKey.values()) {
            String value = values == null || index >= values.size() ? null : values.get(index);
            if (value != null) {
                stocks.put(productId, Long.parseLong(value));
            }
            index++;
        }
        return stocks;
    }

    /**
     * 初始化商品库存（用于活动开始前预热）
     *
     * @param productId 商品ID
     * @param stock     初始库存
     */
    public void initStock(Long productId, Long stock) {
        String stockKey = SeckillRedisKey.calcStockKey(productId);
        RedisUtil.opsForValue().set(stockKey, stock.toString());
        log.info("秒杀商品库存初始化成功，productId: {}, stock: {}", productId, stock);
    }

    /**
     * 回滚用户购买数量（补偿机制）
     * <p>
     * 适用场景：订单超时未支付时，需要恢复用户的限购数量
     *
     * @param userId    用户ID
     * @param productId 商品ID
     * @param quantity  回滚数量
     */
    public void rollbackUserPurchase(Long userId, Long productId, Integer quantity) {
        log.info("开始回滚用户购买数量，userId: {}, productId: {}, quantity: {}", userId, productId, quantity);
        String userKey = SeckillRedisKey.calcUserLimitKey(userId, productId);
        RedisUtil.opsForValue().decrement(userKey, quantity);
        log.info("用户购买数量回滚成功，userId: {}, productId: {}, quantity: {}", userId, productId, quantity);
    }

    /**
     * 检查用户操作频率限制（防止重复点击）
     * <p>
     * 双层限流策略
     * 1. 第1层：本地缓存快速拦截（90%的请求在此拦截，无IO）
     * 2. 第2层：Redis严格保证（防止多实例下的漏网之鱼）
     * <p>
     * 性能优势：
     * - 大部分请求在本地拦截，无需访问Redis
     * - Redis作为兜底，保证严格的限流效果
     * - 即使本地缓存不一致，也不会影响业务正确性
     *
     * @param userId    用户ID
     * @param productId 商品ID
     * @return true-允许操作，false-操作过于频繁
     */
    public boolean checkUserFrequencyLimit(Long userId, Long productId) {
        // Redis Key使用完整格式（便于管理和维护）
        String redisLimitKey = SeckillRedisKey.calcUserFrequencyLimitKey(userId, productId);
        
        // 本地缓存Key使用短格式（节省内存，仅内部使用）
        String localCacheKey = "f:" + userId + ":" + productId;
        
        // 第1层：本地缓存快速检查
        if (userFrequencyLocalCache.getIfPresent(localCacheKey) != null) {
            log.debug("本地缓存拦截重复请求，userId: {}, productId: {}", userId, productId);
            return false;
        }
        
        // 第2层：Redis严格检查（使用完整Key,在redis中可读性更强）
        Boolean success = RedisUtil.template().opsForValue()
                .setIfAbsent(redisLimitKey, "1", 5, TimeUnit.SECONDS);
        
        // 如果Redis设置成功，同步到本地缓存（使用短Key节省内存）
        if (Boolean.TRUE.equals(success)) {
            userFrequencyLocalCache.put(localCacheKey, (byte) 1);
        }
        
        return Boolean.TRUE.equals(success);
    }

    /**
     * 查询用户已购买数量
     *
     * @param userId    用户ID
     * @param productId 商品ID
     * @return 已购买数量
     */
    public Integer getUserPurchasedCount(Long userId, Long productId) {
        String userKey = SeckillRedisKey.calcUserLimitKey(userId, productId);
        String count = RedisUtil.opsForValue().get(userKey);
        return count != null ? Integer.parseInt(count) : 0;
    }

    // ==================== 活动缓存管理 ====================

    /**
     * 缓存活动快照到 Redis + 本地缓存
     * <p>
     * <b>不碰库存 Key</b>：库存是「只增不减要谨慎」的状态，由调用方在明确需要时
     * 通过 {@link #resetStock(SeckillActivity)} 重置。历史上的做法是每次缓存活动都顺手
     * 覆盖库存，结果「编辑一个正在售卖的活动」会把已售出的库存原样复活，
     * 直接导致超卖。
     *
     * @param activity 活动聚合根
     */
    public void cacheActivity(SeckillActivity activity) {
        Long productId = activity.getProductId();
        String activityKey = SeckillRedisKey.calcActivityKey(productId);
        String activityJson = JSON.toJSONString(activity);

        RedisUtil.opsForValue().set(activityKey, activityJson, 86400, TimeUnit.SECONDS);
        // 本地缓存必须同步，否则本实例 10 分钟内仍按旧价格/旧时间放行
        activityLocalCache.put(productId, activity);

        log.info("活动快照缓存到 Redis，productId: {}", productId);
    }

    /**
     * 重置商品秒杀库存（创建活动预热 / 未开始活动改库存）
     * <p>
     * 只允许在「活动尚未开始」或「首次预热」时调用；活动进行中重置库存等于凭空加货。
     * Key 的 TTL 取「活动结束 + 24h」：活动结束后库存 Key 自动消失，不会在 Redis 里永久残留。
     *
     * @param activity 活动聚合根（库存取活动配置值）
     */
    public void resetStock(SeckillActivity activity) {
        String stockKey = SeckillRedisKey.calcStockKey(activity.getProductId());
        RedisUtil.opsForValue().set(stockKey, activity.getStock().toString(),
                activity.getKeyTtlSeconds(), TimeUnit.SECONDS);
        log.info("秒杀库存已重置，productId: {}, stock: {}, ttl: {}s",
                activity.getProductId(), activity.getStock(), activity.getKeyTtlSeconds());
    }

    /**
     * 追加秒杀库存（活动已开始后补货）
     * <p>
     * 只做 {@code INCRBY}，<b>不能用 {@link #resetStock}</b>：重置是覆盖绝对值，
     * 会把已经卖出去的量原样复活，等于凭空加货。调用方必须先过「只增不减」校验。
     * <p>
     * 库存 Key 若已丢失（Redis 数据被清空），INCRBY 会从 0 起算，等于只补了增量——
     * 这是「缓存全丢」场景下的既有取舍，不在这里做对账。
     *
     * @param activity 活动聚合根
     * @param delta    追加数量（必须为正）
     */
    public void increaseStock(SeckillActivity activity, Integer delta) {
        String stockKey = SeckillRedisKey.calcStockKey(activity.getProductId());
        Long remaining = RedisUtil.opsForValue().increment(stockKey, delta);
        // 续上 TTL，避免历史 Key 没有过期时间而永久残留
        RedisUtil.template().expire(stockKey, activity.getKeyTtlSeconds(), TimeUnit.SECONDS);
        log.info("秒杀库存追加成功，productId: {}, delta: {}, remaining: {}",
                activity.getProductId(), delta, remaining);
    }

    /**
     * 刷新库存 Key 的过期时间（活动延长结束时调用）
     * <p>
     * <b>只改 TTL、不动值</b>：延长活动后，Redis 里已写入的 TTL 还是按「旧结束时间 + 24h」算的，
     * Key 会在活动仍在进行时过期 —— 之后下单脚本读到的是「库存 0」，等于活动突然卖不了。
     * EXPIRE 对不存在的 Key 是空操作，不会凭空造出库存。
     *
     * @param activity 活动聚合根
     */
    public void refreshStockTtl(SeckillActivity activity) {
        String stockKey = SeckillRedisKey.calcStockKey(activity.getProductId());
        RedisUtil.template().expire(stockKey, activity.getKeyTtlSeconds(), TimeUnit.SECONDS);
        log.info("秒杀库存 Key TTL 已刷新，productId: {}, ttl: {}s",
                activity.getProductId(), activity.getKeyTtlSeconds());
    }

    /**
     * 库存不存在时才初始化（活动快照回源用）
     * <p>
     * 活动快照有 24h TTL、库存 Key 没有：快照过期回源时库存 Key 往往还在，
     * 这时<b>绝不能</b>按配置库存覆盖，否则已售出的量会被「复活」，直接超卖。
     *
     * @param activity 活动聚合根（库存取活动配置值）
     */
    public void initStockIfAbsent(SeckillActivity activity) {
        String stockKey = SeckillRedisKey.calcStockKey(activity.getProductId());
        Boolean created = RedisUtil.opsForValue().setIfAbsent(stockKey, activity.getStock().toString(),
                activity.getKeyTtlSeconds(), TimeUnit.SECONDS);
        if (Boolean.TRUE.equals(created)) {
            log.info("秒杀库存不存在，按活动配置初始化，productId: {}, stock: {}",
                    activity.getProductId(), activity.getStock());
        }
    }

    /**
     * 从本地缓存和 Redis 获取活动信息
     * <p>
     * 优先级：本地缓存 > Redis > 数据库
     *
     * @param productId 商品ID
     * @return 活动聚合根，不存在返回 null
     */
    public SeckillActivity getCachedActivity(Long productId) {
        return activityLocalCache.get(productId,(k)->{// Caffeine 的 get 方法保证了缓存加载的原子性，避免并发场景下的缓存击穿
            // query from redis
            String activityKey = SeckillRedisKey.calcActivityKey(productId);
            String activityJson = RedisUtil.opsForValue().get(activityKey);
            if (activityJson != null) {
                SeckillActivity activity = JSON.parseObject(activityJson, SeckillActivity.class);
                if(activity != null){
                    return activity;
                }
            }
            // query from db, 后续可以考虑分布式锁
            // 用无边界查询：C 端顾客没有商户归属，按商品查在售活动是跨商户的公开数据，
            // 活动的可售性由自身状态（assertActive）判定，与数据归属无关
            SeckillActivity activity = activityRepository.findByProductIdIgnoreScope(productId);
            if (activity == null) {
                log.warn("秒杀活动不存在，productId: {}", productId);
                // 下单时查不到活动是「业务结果」（活动下线 / 从未开售），不是调用方传参错误：
                // 用 ClientFaultException 会把它算成 400，污染参数错误面板
                throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, SeckillI18nKey.SECKILL_ACTIVITY_NOT_FOUND);
            }
            // 缓存到 Redis；库存 Key 只在缺失时补建，快照过期回源不能把已售库存覆盖回配置库存
            // get 的加载回调返回后会自动写入本地缓存，不能在回调内对同一 Key 再次 put
            RedisUtil.opsForValue().set(activityKey, JSON.toJSONString(activity), 86400, TimeUnit.SECONDS);
            this.initStockIfAbsent(activity);
            return activity;
        });
    }

    /**
     * 删除活动缓存（Redis + 本地缓存）
     *
     * @param productId 商品ID
     */
    public void removeCachedActivity(Long productId) {
        // 删除 Redis 缓存：活动快照 + 库存 Key（库存 Key 不清会让「已删除/已换商品」的旧库存继续被读到）
        String activityKey = SeckillRedisKey.calcActivityKey(productId);
        String stockKey = SeckillRedisKey.calcStockKey(productId);
        RedisUtil.template().delete(List.of(activityKey, stockKey));

        // 删除本地缓存
        activityLocalCache.invalidate(productId);
        // 通知其它实例清掉各自的本地缓存，否则它们 10 分钟内还会用已删除的活动放行下单
        publishActivityInvalidation(productId);

        log.info("活动缓存已删除（Redis + 本地缓存），productId: {}", productId);
    }

    /**
     * 广播活动缓存失效（多实例本地 Caffeine 同步）
     * <p>
     * 未开启 {@code youyu.cache-sync.enabled} 时是空操作 —— 单实例部署没有其它副本要通知。
     *
     * @param productId 商品ID
     */
    public void publishActivityInvalidation(Long productId) {
        CacheSyncPublisher publisher = cacheSyncPublisherProvider.getIfAvailable();
        if (publisher == null) {
            log.debug("缓存同步未启用，跳过活动缓存广播，productId: {}", productId);
            return;
        }
        publisher.publishCacheClean(CACHE_SYNC_TYPE, CACHE_SYNC_SUB_TYPE, productId.toString());
        log.info("已广播活动缓存失效，productId: {}", productId);
    }

    /**
     * 清理本实例的活动本地缓存（缓存同步消费入口）
     * <p>
     * 活动快照在本地有一层 Caffeine 缓存（10 分钟）。多实例部署时，A 实例删/改活动只清了
     * A 自己的缓存，B 实例还会按旧活动放行下单。所以这里实现框架的
     * {@link CacheCleanHandler}，消费广播消息清掉各实例的本地副本
     * （{@code youyu.cache-sync.enabled=true} 时框架才会广播/消费）。
     *
     * @param cacheKey 消息里的商品ID
     */
    @Override
    public void cacheSync(String type, String subType, String cacheKey, Map<String, String> metadata) {
        try {
            invalidateLocalActivityCache(Long.valueOf(cacheKey));
        } catch (NumberFormatException e) {
            // 缓存 Key 是本服务自己发的 productId，出现非法值说明消息被写坏了，记日志即可
            log.warn("活动缓存 Key 非法，忽略本次清理，cacheKey: {}", cacheKey);
        }
    }

    @Override
    public String supportType() {
        return CACHE_SYNC_TYPE;
    }

    @Override
    public String supportSubType() {
        return CACHE_SYNC_SUB_TYPE;
    }

    /**
     * 只清本地缓存（不动 Redis、不再广播，避免消息回环）
     *
     * @param productId 商品ID
     */
    private void invalidateLocalActivityCache(Long productId) {
        activityLocalCache.invalidate(productId);
        log.info("收到缓存失效广播，已清理本实例活动缓存，productId: {}", productId);
    }
}
