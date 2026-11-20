package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 创建岗位请求
 */
@Data
@CheckForm(label = "创建岗位")
public class CreatePostRequest implements Form {

    private String postCode;
    private String postName;
    private Integer sortOrder;
    private String remark;

    @Override
    public void validate() {
        I18N.assertTrue(postCode != null && !postCode.isBlank(), "岗位编码不能为空");
        I18N.assertTrue(postCode.matches("^[A-Za-z0-9_]+$"), "岗位编码只允许字母、数字和下划线");
        I18N.assertTrue(postName != null && !postName.isBlank(), "岗位名称不能为空");
    }
}
