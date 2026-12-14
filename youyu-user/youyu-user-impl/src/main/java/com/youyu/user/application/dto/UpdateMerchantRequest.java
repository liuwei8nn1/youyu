package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.I18N;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

/**
 * 更新商户请求
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm(label = "更新商户")
@Schema(description = "更新商户请求")
public class UpdateMerchantRequest implements Form {

    @Schema(description = "商户ID")
    private Long id;
    @Schema(description = "商户名称（店铺名）")
    private String merchantName;

    /**
     * 商户编码：仅平台可改
     */
    @Schema(description = "商户编码（仅平台可改）")
    private String merchantCode;
    @Schema(description = "店铺 Logo URL")
    private String logo;
    @Schema(description = "店铺横幅 URL")
    private String banner;
    @Schema(description = "店铺简介")
    private String description;
    @Schema(description = "联系人")
    private String contactName;
    @Schema(description = "联系电话")
    private String contactPhone;

    /**
     * 营业状态：仅平台可改
     */
    @Schema(description = "营业状态（0-停业 1-营业，仅平台可改）")
    private Integer status;

    /**
     * 乐观锁版本号：编辑表单原样回传，用于判断「打开表单后有没有人改过」
     */
    @Schema(description = "乐观锁版本号（编辑回显时带回，可不传）")
    private Integer version;

    @Override
    public void validate() {
        AssertParam.assertTrue(id != null, "商户ID不能为空");
        if (merchantCode != null && !merchantCode.isBlank()) {
            AssertParam.assertTrue(merchantCode.matches("^[A-Z0-9_]+$"), "商户编码只允许大写字母、数字和下划线");
        }
        if (contactPhone != null && !contactPhone.isBlank()) {
            AssertParam.assertTrue(contactPhone.matches("^1[3-9]\\d{9}$"), "联系电话格式错误");
        }
    }
}