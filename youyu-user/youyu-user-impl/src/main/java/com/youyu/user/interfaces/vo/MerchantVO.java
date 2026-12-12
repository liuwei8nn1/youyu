package com.youyu.user.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商户视图对象
 * <p>
 * 对 C 端（顾客浏览店铺）只暴露店铺展示信息，联系人/电话仅 B 端可见，
 * 由 {@code MerchantController} 拆分不同的 VO 输出。
 */
@Data
@Schema(description = "商户视图对象")
public class MerchantVO {

    @Schema(description = "商户ID")
    private String id;

    /** 商户名称（店铺名） */
    @Schema(description = "商户名称（店铺名）")
    private String merchantName;

    /** 商户编码（唯一） */
    @Schema(description = "商户编码")
    private String merchantCode;

    /** 店铺Logo URL */
    @Schema(description = "Logo URL")
    private String logo;

    /** 店铺横幅 URL */
    @Schema(description = "横幅 URL")
    private String banner;

    /** 店铺简介 */
    @Schema(description = "简介")
    private String description;

    /** 状态: 0-停业, 1-营业 */
    @Schema(description = "营业状态（0-停业 1-营业）（0-禁用 1-启用）", allowableValues = {"0", "1"})
    private Integer status;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    /**
     * 乐观锁版本号
     * <p>编辑表单原样回传，服务端据此判断「打开表单后有没有人改过」。
     */
    @Schema(description = "乐观锁版本号（编辑时回传）")
    private Integer version;

    // ==================== 仅 B 端可见 ====================

    /** 联系人 */
    @Schema(description = "联系人")
    private String contactName;

    /** 联系电话 */
    @Schema(description = "联系电话")
    private String contactPhone;
}