package com.youyu.user.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.PasswordPolicy;
import com.youyu.user.api.constant.UserI18nKey;
import lombok.Data;

/**
 * 开通商户请求
 * <p>
 * 开通商户 = 建商户 + 建主账号，所以必须同时给出 owner 的登录名与初始密码：
 * 只有商户没有账号，等于开了个没人能进的空壳。
 * <p>
 * 主账号角色（{@code MERCHANT_OWNER}）固定由本流程分配，请求体里不接受 roleIds
 * —— 那是提权入口，授权接口已经禁止分配该角色。
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Data
@CheckForm
@Schema(description = "开通商户请求")
public class CreateMerchantRequest implements Form {

    @Schema(description = "商户名称（店铺名）")
    private String merchantName;
    @Schema(description = "商户编码（大写字母 / 数字 / 下划线，全局唯一）")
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
     * 状态: 0-停业, 1-营业；不传默认营业
     */
    @Schema(description = "营业状态（0-停业 1-营业，不传默认营业）")
    private Integer status;

    // ==================== 主账号 ====================

    /** 主账号登录名（全局唯一） */
    @Schema(description = "主账号登录名（全局唯一）")
    private String ownerUsername;
    /** 主账号初始密码（首次登录会被强制修改） */
    @Schema(description = "主账号初始密码（首次登录会被强制修改）")
    private String ownerPassword;
    /** 主账号手机号 */
    @Schema(description = "主账号手机号")
    private String ownerPhone;
    /** 主账号邮箱 */
    @Schema(description = "主账号邮箱")
    private String ownerEmail;

    @Override
    public void validate() {
        AssertParam.assertTrue(merchantName != null && !merchantName.isBlank(), UserI18nKey.MERCHANT_NAME_REQUIRED);
        AssertParam.assertTrue(merchantCode != null && !merchantCode.isBlank(), UserI18nKey.MERCHANT_CODE_REQUIRED);
        AssertParam.assertTrue(merchantCode != null && merchantCode.matches("^[A-Z0-9_]+$"), UserI18nKey.MERCHANT_CODE_FORMAT_INVALID);
        if (contactPhone != null && !contactPhone.isBlank()) {
            AssertParam.assertTrue(contactPhone.matches("^1[3-9]\\d{9}$"), UserI18nKey.MERCHANT_CONTACT_PHONE_INVALID);
        }

        AssertParam.assertTrue(ownerUsername != null && !ownerUsername.isBlank(), UserI18nKey.MERCHANT_OWNER_USERNAME_REQUIRED);
        AssertParam.assertTrue(ownerPassword != null && !ownerPassword.isBlank(), UserI18nKey.MERCHANT_OWNER_PASSWORD_REQUIRED);
        PasswordPolicy.validate(ownerPassword);
        if (ownerPhone != null && !ownerPhone.isBlank()) {
            AssertParam.assertTrue(ownerPhone.matches("^1[3-9]\\d{9}$"), UserI18nKey.MERCHANT_OWNER_PHONE_INVALID);
        }
        if (ownerEmail != null && !ownerEmail.isBlank()) {
            AssertParam.assertTrue(ownerEmail.matches("^[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), UserI18nKey.MERCHANT_OWNER_EMAIL_INVALID);
        }
    }
}
