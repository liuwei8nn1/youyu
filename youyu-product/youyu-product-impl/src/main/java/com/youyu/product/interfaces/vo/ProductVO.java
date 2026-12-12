package com.youyu.product.interfaces.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品视图对象
 * <p>
 * 面向前端展示，Long 类型 ID 转为 String 避免 JavaScript 精度丢失。
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
public class ProductVO {

    private String id;

    /** 所属商户ID */
    private String merchantId;

    private String productName;
    private String description;
    private BigDecimal price;
    private Long stock;
    private Integer status;
    private Boolean seckill;

    /** 秒杀开始时间 */
    private LocalDateTime seckillStartTime;

    /** 秒杀结束时间 */
    private LocalDateTime seckillEndTime;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    /**
     * 乐观锁版本号
     * <p>编辑表单原样回传，服务端据此判断「打开表单后有没有人改过」。
     */
    private Integer version;
}