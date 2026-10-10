package com.youyu.user.interfaces.vo;

import lombok.Data;

/**
 * C 端店铺展示视图
 * <p>
 * 顾客浏览商城时只能看到这些字段，联系人 / 联系电话属于商户经营信息，
 * 不应出现在 C 端接口的响应里。
 */
@Data
public class ShopVO {

    private String id;

    private String merchantName;

    private String logo;

    private String banner;

    private String description;

    /** 是否营业中（C 端据此决定能否下单） */
    private Boolean open;
}