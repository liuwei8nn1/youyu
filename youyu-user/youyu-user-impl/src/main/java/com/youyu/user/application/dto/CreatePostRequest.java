package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 创建岗位请求
 */
@Data
@CheckForm(label = "创建岗位")
@Schema(description = "创建岗位请求")
public class CreatePostRequest implements Form {

    @Schema(description = "岗位编码（字母 / 数字 / 下划线）")
    private String postCode;
    @Schema(description = "岗位名称")
    private String postName;
    @Schema(description = "排序值")
    private Integer sortOrder;
    @Schema(description = "备注")
    private String remark;

    @Override
    public void validate() {
        AssertParam.assertTrue(postCode != null && !postCode.isBlank(), "岗位编码不能为空");
        AssertParam.assertTrue(postCode.matches("^[A-Za-z0-9_]+$"), "岗位编码只允许字母、数字和下划线");
        AssertParam.assertTrue(postName != null && !postName.isBlank(), "岗位名称不能为空");
    }
}
