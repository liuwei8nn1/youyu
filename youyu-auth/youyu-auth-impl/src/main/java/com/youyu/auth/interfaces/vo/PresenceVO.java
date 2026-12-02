package com.youyu.auth.interfaces.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户在线状态视图对象
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PresenceVO {

    private String deviceId;
    private long timestamp;
}
