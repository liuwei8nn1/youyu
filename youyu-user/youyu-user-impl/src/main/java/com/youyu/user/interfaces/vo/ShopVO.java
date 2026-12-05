package com.youyu.user.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * C 端店铺展示视图
 * <p>
 * 顾客浏览商城时只能看到这些字段，联系人 / 联系电话属于商户经营信息，
 * 不应出现在 C 端接口的响应里。
 */
@Data
@Schema(description = "C 端店铺展示视图")
public class ShopVO {

    @Schema(description = "商户ID")
    private String id;

    @Schema(description = "店铺名称")
    private String merchantName;

    @Schema(description = "店铺 Logo URL")
    private String logo;

    @Schema(description = "店铺横幅 URL")
    private String banner;

    @Schema(description = "店铺简介")
    private String description;

    /** 是否营业中（C 端据此决定能否下单） */
    @Schema(description = "是否营业中")
    private Boolean open;
}