package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 员工启停请求
 */
@Data
@CheckForm(label = "员工启停")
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
        AssertParam.assertTrue(id != null, "员工ID不能为空");
        AssertParam.assertTrue(status != null && (status == 0 || status == 1), "状态只能为 0 或 1");
    }
}
