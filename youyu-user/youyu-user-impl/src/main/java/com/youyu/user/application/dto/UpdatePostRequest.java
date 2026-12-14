package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 更新岗位请求
 * <p>岗位编码与归属不允许修改，故不含 {@code postCode} / {@code merchantId}
 */
@Data
@CheckForm(label = "更新岗位")
@Schema(description = "更新岗位请求")
public class UpdatePostRequest implements Form {

    @Schema(description = "岗位ID")
    private Long id;
    @Schema(description = "岗位名称")
    private String postName;
    @Schema(description = "排序值")
    private Integer sortOrder;
    @Schema(description = "启用状态（0-禁用 1-启用）", allowableValues = {"0", "1"})
    private Integer status;
    @Schema(description = "备注")
    private String remark;

    @Override
    public void validate() {
        AssertParam.assertTrue(id != null, "岗位ID不能为空");
        AssertParam.assertTrue(postName != null && !postName.isBlank(), "岗位名称不能为空");
    }
}
