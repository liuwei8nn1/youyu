package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.util.List;

/**
 * 更新员工请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "更新员工")
public class UpdateEmployeeRequest implements Form {

    private Long id;
    private Long deptId;
    private String position;
    private Integer status;
    private List<Long> roleIds;

    @Override
    public void validate() {
        I18N.assertTrue(id != null, "员工ID不能为空");
    }
}