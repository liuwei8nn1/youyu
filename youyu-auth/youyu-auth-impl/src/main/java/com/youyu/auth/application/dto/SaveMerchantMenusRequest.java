package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

import java.util.List;

/**
 * 保存商户可用菜单入参（平台侧）
 */
@Data
@CheckForm(label = "配置商户功能权限")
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
        if (merchantId == null || merchantId <= 0) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_MERCHANT_ID_REQUIRED));
        }
    }
}
