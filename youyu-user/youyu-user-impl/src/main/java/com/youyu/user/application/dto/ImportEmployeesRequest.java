package com.youyu.user.application.dto;

import java.util.List;

import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 员工批量导入请求
 * <p>
 * <b>服务端只收 JSON，不解析 Excel</b>：xls/xlsx 由前端解析成行数据后提交，
 * 服务端只做逐行校验与落库。这样解析的 CPU / 内存都在浏览器侧，
 * 也避免服务端为「一个导入功能」再多引一套 POI 依赖。
 */
@Data
@CheckForm(label = "批量导入员工")
public class ImportEmployeesRequest implements Form {

    /** 待导入行，字段与单个创建员工一致 */
    private List<CreateEmployeeRequest> rows;

    @Override
    public void validate() {
        AssertParam.assertTrue(rows != null && !rows.isEmpty(), "导入数据不能为空");
    }
}
