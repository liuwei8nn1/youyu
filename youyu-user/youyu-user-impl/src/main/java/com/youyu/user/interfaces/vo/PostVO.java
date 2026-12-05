package com.youyu.user.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 岗位VO
 */
@Data
@Schema(description = "岗位VO")
public class PostVO {
    @Schema(description = "岗位ID")
    private Long id;

    /** 所属商户ID（0 = 平台岗位） */
    @Schema(description = "所属商户ID（0 = 平台岗位）")
    private Long merchantId;

    /** 所属商户名称（平台岗位为 null） */
    @Schema(description = "商户名称（店铺名）")
    private String merchantName;

    @Schema(description = "岗位编码")
    private String postCode;
    @Schema(description = "岗位名称")
    private String postName;
    @Schema(description = "排序值")
    private Integer sortOrder;
    @Schema(description = "启用状态（0-禁用 1-启用）", allowableValues = {"0", "1"})
    private Integer status;
    @Schema(description = "备注")
    private String remark;
    @Schema(description = "创建时间")
    private LocalDateTime createTime;
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;
}
