package com.youyu.user.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商户视图对象
 * <p>
 * 对 C 端（顾客浏览店铺）只暴露店铺展示信息，联系人/电话仅 B 端可见，
 * 由 {@code MerchantController} 拆分不同的 VO 输出。
 */
@Data
public class MerchantVO {

    private String id;

    /** 商户名称（店铺名） */
    private String merchantName;

    /** 商户编码（唯一） */
    private String merchantCode;

    /** 店铺Logo URL */
    private String logo;

    /** 店铺横幅 URL */
    private String banner;

    /** 店铺简介 */
    private String description;

    /** 状态: 0-停业, 1-营业 */
    private Integer status;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    // ==================== 仅 B 端可见 ====================

    /** 联系人 */
    private String contactName;

    /** 联系电话 */
    private String contactPhone;
}