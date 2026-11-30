package com.youyu.auth.application.dto;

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
public class KickOnlineUserRequest implements Form {

    /** 用户身份ID */
    private Long identityId;
    /** 用户类型：1-顾客 2-员工 */
    private Integer userType;
    /** 设备记录ID（yy_user_device.id） */
    private Long deviceId;

    @Override
    public void validate() {
        if (identityId == null) {
            throw new ValidateException("身份ID不能为空");
        }
        if (userType == null) {
            throw new ValidateException("用户类型不能为空");
        }
        if (deviceId == null) {
            throw new ValidateException("设备ID不能为空");
        }
    }
}
