package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 更新岗位请求
 * <p>岗位编码与归属不允许修改，故不含 {@code postCode} / {@code merchantId}
 */
@Data
@CheckForm(label = "更新岗位")
public class UpdatePostRequest implements Form {

    private Long id;
    private String postName;
    private Integer sortOrder;
    private Integer status;
    private String remark;

    @Override
    public void validate() {
        I18N.assertTrue(id != null, "岗位ID不能为空");
        I18N.assertTrue(postName != null && !postName.isBlank(), "岗位名称不能为空");
    }
}
