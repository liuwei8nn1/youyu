package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Data;

/**
 * 创建岗位请求
 */
@Data
@CheckForm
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
        AssertParam.assertTrue(postCode != null && !postCode.isBlank(), UserI18nKey.POST_CODE_REQUIRED);
        AssertParam.assertTrue(postCode.matches("^[A-Za-z0-9_]+$"), UserI18nKey.POST_CODE_FORMAT_INVALID);
        AssertParam.assertTrue(postName != null && !postName.isBlank(), UserI18nKey.POST_NAME_REQUIRED);
    }
}
