package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 员工启停请求
 */
@Data
@CheckForm(label = "员工启停")
public class UpdateEmployeeStatusRequest implements Form {

    /** 状态: 0-禁用, 1-启用 */
    private Integer status;

    /** 禁用原因 */
    private String reason;

    @Override
    public void validate() {
        I18N.assertTrue(status != null && (status == 0 || status == 1), "状态只能为 0 或 1");
    }
}
