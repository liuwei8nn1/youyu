package com.youyu.auth.application.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.common.validator.CheckForm;
import com.youyu.common.validator.Form;
import com.youyu.common.validator.ValidateException;
import lombok.Data;

/**
 * 强制下线请求（管理端）
 * <p>
 * 三个字段都必填：只给 {@code deviceId} 能定位设备，但带上身份可以拦住
 * 「设备ID与身份不匹配」的误踢。
 */
@Data
@CheckForm(label = "强制下线")
@Schema(description = "强制下线请求（管理端）")
public class KickOnlineUserRequest implements Form {

    /** 用户身份ID */
    @Schema(description = "用户身份ID")
    private Long identityId;
    /** 用户类型：1-顾客 2-员工 */
    @Schema(description = "用户类型：1-顾客 2-员工", allowableValues = {"0", "1", "2"})
    private Integer userType;
    /** 设备记录ID（yy_user_device.id） */
    @Schema(description = "设备记录ID（yy_user_device.id）")
    private Long deviceId;

    @Override
    public void validate() {
        if (identityId == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_IDENTITY_ID_REQUIRED));
        }
        if (userType == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_USER_TYPE_REQUIRED));
        }
        if (deviceId == null) {
            throw new ValidateException(I18N.msg(AuthI18nKey.AUTH_DEVICE_ID_REQUIRED));
        }
    }
}
