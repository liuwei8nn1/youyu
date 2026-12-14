package com.youyu.user.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.util.List;

/**
 * 替换员工角色请求
 * <p>
 * 传全量目标角色，auth 侧按差集做增删；空列表表示清空。
 * <p>
 * 员工ID由请求体携带（接口路径已扁平化，不再使用路径变量）。
 */
@Data
@CheckForm(label = "替换员工角色")
public class ReplaceEmployeeRolesRequest implements Form {

    /** 员工ID */
    private Long id;

    /** 全量目标角色ID，空列表表示清空 */
    private List<Long> roleIds;

    @Override
    public void validate() {
        AssertParam.assertTrue(id != null, "员工ID不能为空");
    }
}
