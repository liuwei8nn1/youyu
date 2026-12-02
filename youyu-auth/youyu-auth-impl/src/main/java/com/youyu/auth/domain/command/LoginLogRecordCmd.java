package com.youyu.auth.domain.command;

import lombok.Builder;

/**
 * 登录日志记录参数。
 * <p>
 * 成功与失败共用一套字段，失败时额外携带 {@code failReason}。
 */
@Builder(toBuilder = true)
public record LoginLogRecordCmd(Long identityId,
                                Long userId,
                                String username,
                                Integer userType,
                                String loginType,
                                String clientType,
                                String failReason,
                                String ip,
                                String userAgent,
                                String deviceUniqueId) {
}
