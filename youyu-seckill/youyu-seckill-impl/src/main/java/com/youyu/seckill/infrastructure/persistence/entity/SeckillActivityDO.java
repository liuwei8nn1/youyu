package com.youyu.seckill.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.youyu.framework.datasource.mybatis.Bean;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 秒杀活动DO（基础设施层 - 数据库实体）
 * <p>
 * 实现 {@link MerchantScoped}：活动归属商品所属商户，
 * 租户插件据此给商户员工追加 {@code merchant_id}，只能看到/修改本商户的活动。
 */
@Data
@TableName("yy_seckill_activity")
public class SeckillActivityDO implements Bean<Long>, MerchantScoped, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属商户ID（从商品继承） */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long merchantId;

    private Long productId;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    private Integer stock;

    private Integer limitPerUser;

    /** 秒杀价格：下单金额按此价计算，必须落库 */
    private BigDecimal seckillPrice;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    /**
     * 乐观锁版本号
     * <p>两人同时编辑同一活动时，后提交的直接失败——补库存的 delta 依赖读取值，合并会算错。
     */
    @Version
    @TableField(fill = FieldFill.INSERT)
    private Integer version;

    // ==================== 字段常量定义 ====================
    public static final String ID = "id";
    public static final String MERCHANT_ID = "merchant_id";
    public static final String PRODUCT_ID = "product_id";
    public static final String START_TIME = "start_time";
    public static final String END_TIME = "end_time";
    public static final String STOCK = "stock";
    public static final String LIMIT_PER_USER = "limit_per_user";
    public static final String SECKILL_PRICE = "seckill_price";
    public static final String VERSION = "version";
}
