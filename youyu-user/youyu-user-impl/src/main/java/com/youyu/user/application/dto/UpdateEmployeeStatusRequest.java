package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Data;

/**
 * 员工启停请求
 */
@Data
@CheckForm
@Schema(description = "员工启停请求")
public class UpdateEmployeeStatusRequest implements Form {

    /** 员工ID（接口路径扁平化后由请求体携带，不再走路径变量） */
    @Schema(description = "主键ID")
    private Long id;

    /** 状态: 0-禁用, 1-启用 */
    @Schema(description = "状态")
    private Integer status;

    /** 禁用原因 */
    @Schema(description = "原因")
    private String reason;

    @Override
    public void validate() {
        AssertParam.assertTrue(id != null, UserI18nKey.EMPLOYEE_ID_REQUIRED);
        AssertParam.assertTrue(status != null && (status == 0 || status == 1), UserI18nKey.EMPLOYEE_STATUS_INVALID);
    }
}
