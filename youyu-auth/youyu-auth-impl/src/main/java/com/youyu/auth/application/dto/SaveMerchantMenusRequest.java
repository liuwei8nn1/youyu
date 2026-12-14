package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import lombok.Data;

import java.util.List;
import com.youyu.common.i18n.AssertParam;

/**
 * 保存商户可用菜单入参（平台侧）
 */
@Data
@CheckForm
@Schema(description = "保存商户可用菜单入参（平台侧）")
public class SaveMerchantMenusRequest implements Form {

    /** 目标商户ID（正整数） */
    @Schema(description = "目标商户ID")
    private Long merchantId;

    /** 目标菜单ID列表，全量替换语义 */
    @Schema(description = "全量目标菜单ID列表")
    private List<Long> menuIds;

    @Override
    public void validate() {
        AssertParam.assertTrue(merchantId != null && merchantId > 0, AuthI18nKey.AUTH_MERCHANT_ID_REQUIRED);
    }
}
