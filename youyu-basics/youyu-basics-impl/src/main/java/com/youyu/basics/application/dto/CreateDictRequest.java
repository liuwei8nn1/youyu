package com.youyu.basics.application.dto;

import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 字典创建请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "创建字典")
public class CreateDictRequest implements Form {

    private String dictType;
    private String dictKey;
    private String dictValue;
    private String dictLabel;
    private Integer sortOrder;
    private String remark;

    @Override
    public void validate() {
        I18N.assertTrue(dictType != null && !dictType.isBlank(), "字典类型不能为空");
        I18N.assertTrue(dictKey != null && !dictKey.isBlank(), "字典键不能为空");
        I18N.assertTrue(dictValue != null && !dictValue.isBlank(), "字典值不能为空");
        I18N.assertTrue(dictLabel != null && !dictLabel.isBlank(), "字典标签不能为空");
    }
}