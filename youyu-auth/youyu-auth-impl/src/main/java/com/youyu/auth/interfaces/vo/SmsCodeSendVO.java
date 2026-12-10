package com.youyu.auth.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 发送短信验证码的响应
 * <p>
 * 成功也把冷却秒数带回去，前端拿到就立刻开始倒计时，不用等下一次被 429 才知道要等。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SmsCodeSendVO {

    @Schema(description = "多少秒后可以重新发送")
    private Integer resendAfterSeconds;
}
