package com.youyu.seckill.domain.model;

import com.youyu.common.i18n.I18N;
import com.youyu.seckill.api.constant.SeckillI18nKey;
import lombok.Getter;

import com.youyu.common.exception.DomainException;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 秒杀活动聚合根（领域层）
 * <p>
 * 职责：
 * 1. 封装秒杀活动的核心业务逻辑
 * 2. 保证秒杀活动数据的一致性
 * 3. 提供活动状态判断方法
 */
@Getter
@Setter
public class SeckillActivity implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 活动ID */
    private Long id;

    /** 所属商户ID（从商品继承，与创建者的商户边界一致） */
    private Long merchantId;

    /** 商品ID */
    private Long productId;

    /** 活动开始时间 */
    private LocalDateTime startTime;

    /** 活动结束时间 */
    private LocalDateTime endTime;

    /** 秒杀库存 */
    private Integer stock;

    /** 每人限购数量 */
    private Integer limitPerUser;

    /** 秒杀价格 */
    private BigDecimal seckillPrice;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /**
     * 乐观锁版本号（持久化层维护）
     * <p>
     * 冲突必须拒绝、不能合并：补库存的增量是「提交值 - 读取值」算出来的，
     * 两次并发编辑各按自己的旧值算 delta，Redis 里的余量会多算或少算。
     */
    private Integer version;

    // ==================== 常量定义 ====================

    /**
     * 默认每人限购数量
     */
    private static final int DEFAULT_LIMIT_PER_USER = 1;

    /**
     * 限购记录在活动结束后还要保留的时长（秒）
     */
    private static final long LIMIT_RECORD_TTL_BUFFER_SECONDS = 86400;

    /**
     * 无参构造函数（供 MapStruct 使用）
     */
    public SeckillActivity() {
    }

    private SeckillActivity(Long id, Long merchantId, Long productId, LocalDateTime startTime,
                            LocalDateTime endTime, Integer stock, Integer limitPerUser,
                            LocalDateTime createTime, LocalDateTime updateTime) {
        this.id = id;
        this.merchantId = merchantId;
        this.productId = productId;
        this.startTime = startTime;
        this.endTime = endTime;
        this.stock = stock;
        this.limitPerUser = limitPerUser;
        this.createTime = createTime;
        this.updateTime = updateTime;
    }

    /**
     * 创建秒杀活动
     *
     * @param merchantId   所属商户ID（从商品继承）
     * @param productId    商品ID
     * @param startTime    开始时间
     * @param endTime      结束时间
     * @param stock        库存
     * @param limitPerUser 每人限购
     * @param seckillPrice 秒杀价格
     * @return 秒杀活动聚合根
     */
    public static SeckillActivity create(Long merchantId, Long productId, LocalDateTime startTime,
                                                                        LocalDateTime endTime, Integer stock,
                                                                        Integer limitPerUser, BigDecimal seckillPrice) {
        SeckillActivity activity = new SeckillActivity();
        activity.merchantId = merchantId;
        activity.productId = productId;
        activity.startTime = startTime;
        activity.endTime = endTime;
        activity.stock = stock;
        activity.limitPerUser = limitPerUser != null ? limitPerUser : DEFAULT_LIMIT_PER_USER;
        activity.seckillPrice = seckillPrice;
        activity.createTime = LocalDateTime.now();
        activity.updateTime = LocalDateTime.now();
        return activity;
    }

    /**
     * 从数据库恢复活动（用于查询）
     */
    public static SeckillActivity restore(Long id, Long merchantId, Long productId, LocalDateTime startTime,
                                                                         LocalDateTime endTime, Integer stock,
                                                                         Integer limitPerUser, BigDecimal seckillPrice,
                                                                         LocalDateTime createTime,
                                                                         LocalDateTime updateTime,
                                                                         Integer version) {
        SeckillActivity activity = new SeckillActivity();
        activity.id = id;
        activity.merchantId = merchantId;
        activity.productId = productId;
        activity.startTime = startTime;
        activity.endTime = endTime;
        activity.stock = stock;
        activity.limitPerUser = limitPerUser;
        activity.seckillPrice = seckillPrice;
        activity.createTime = createTime;
        activity.updateTime = updateTime;
        activity.version = version;
        return activity;
    }

    /**
     * 验证活动数据
     */
    public void validate() {
        if (merchantId == null || merchantId < 0) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_MERCHANT_ID_INVALID));
        }
        if (productId == null || productId <= 0) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_PRODUCT_ID_INVALID));
        }
        if (startTime == null) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_START_TIME_REQUIRED));
        }
        if (endTime == null) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_END_TIME_REQUIRED));
        }
        if (startTime.isAfter(endTime)) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_TIME_ORDER_INVALID));
        }
        if (stock == null || stock <= 0) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_STOCK_POSITIVE));
        }
        if (limitPerUser == null || limitPerUser <= 0) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_LIMIT_POSITIVE));
        }
        if (seckillPrice == null || seckillPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_PRICE_POSITIVE));
        }
    }

    /**
     * 判断活动是否未开始
     */
    public boolean isNotStarted() {
        return LocalDateTime.now().isBefore(startTime);
    }

    /**
     * 判断活动是否已经开始（含已结束）
     * <p>
     * 活动一旦开始，商品/秒杀价/开始时间/限购即锁定，库存只允许增加。
     */
    public boolean isStarted() {
        return !isNotStarted();
    }

    /**
     * 判断活动是否已结束
     */
    public boolean isEnded() {
        return LocalDateTime.now().isAfter(endTime);
    }

    /**
     * 校验活动是否正在进行中
     *
     * @throws DomainException 活动未开始或已结束
     */
    public void assertActive() {
        if (isEnded()) {
            throw new DomainException(I18N.msg(SeckillI18nKey.SECKILL_ENDED));
        }
        if (isNotStarted()) {
            throw new DomainException(I18N.msg(SeckillI18nKey.SECKILL_NOT_STARTED));
        }
    }

    /**
     * 获取校验后的秒杀价格（保证不为空）
     *
     * @return 秒杀价格
     * @throws IllegalArgumentException 如果价格为 null
     */
    public BigDecimal getValidatedSeckillPrice() {
        if (seckillPrice == null) {
            throw new IllegalArgumentException(I18N.msg(SeckillI18nKey.SECKILL_PRICE_NOT_CONFIGURED, productId));
        }
        return seckillPrice;
    }

    /**
     * 活动相关 Redis Key 的 TTL（秒）
     * <p>
     * 库存 Key、用户限购记录 Key 共用这个口径：<b>活动结束 + 24h</b>。
     * <ul>
     *   <li>写死 24h 会让超过一天的活动在第二天自动重置限购，同一个人能再买一轮</li>
     *   <li>库存 Key 不设 TTL 会永久残留，活动多了在 Redis 里越积越多</li>
     * </ul>
     * <b>延长结束时间后必须刷新 TTL</b>：已写入的 Key 仍按旧结束时间算，
     * 不刷新会在活动还没结束时过期（库存 Key 过期 = 活动突然卖不动）。
     * 库存 Key 由 {@code updateActivity} 调 {@code refreshStockTtl} 续期；
     * 用户限购 Key 则是「下次抢购时重新 EXPIRE」——期间若已过期，该用户能再买一轮，
     * 属于已知取舍（要彻底解决只能逐用户延 TTL，代价不值得）。
     *
     * @return Key TTL（秒），不小于 24h
     */
    public long getKeyTtlSeconds() {
        long secondsToEnd = Duration.between(LocalDateTime.now(), endTime).getSeconds();
        return Math.max(secondsToEnd + LIMIT_RECORD_TTL_BUFFER_SECONDS, LIMIT_RECORD_TTL_BUFFER_SECONDS);
    }

    /**
     * 设置ID（供仓储层使用）
     *
     * @param id 活动ID
     */
    public void setId(Long id) {
        this.id = id;
    }
}
