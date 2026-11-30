package com.youyu.auth.domain.model;

import com.youyu.common.enums.TerminalType;
import com.youyu.common.util.UserAgentUtil;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户设备聚合根
 */
@Getter
public class UserDevice extends BaseDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

	// 供仓储实现回填ID
	@Setter
	@Getter
    private Long id;

	@Getter
    private Long identityId;
    private String deviceUniqueId;
    /** 终端类型 code（见 {@link TerminalType}），客户端上报；仅用于展示与统计 */
    private String clientType;
	/**
	 * -- SETTER --
	 *  设置设备名称
	 */
	@Setter
	private String deviceName;
    private String os;
    private String browser;
    private String ip;
    private String userAgent;
    private LocalDateTime loginTime;
    private Integer status; // 1-在线 0-已登出

    public UserDevice() {
    }

    /**
     * 创建新的设备记录
     *
     * @param identityId     用户身份ID
     * @param deviceUniqueId 设备唯一标识（由客户端生成，端类型已拼进前缀）
     * @param clientType     终端类型 code，非法/为空归一为 {@code UNKNOWN}
     * @param ip             登录 IP
     * @param userAgent      原始 UA，用于解析 os / browser
     */
    public static UserDevice create(Long identityId, String deviceUniqueId, String clientType,
                                    String ip, String userAgent) {
        UserDevice device = new UserDevice();
        device.identityId = identityId;
        device.deviceUniqueId = deviceUniqueId;
        device.clientType = TerminalType.normalize(clientType);
        device.ip = ip;
        device.userAgent = userAgent;
        device.resolveClientInfo(userAgent);
        device.loginTime = LocalDateTime.now();
        device.status = 1; // 在线
        device.initTime(LocalDateTime.now());
        return device;
    }

    /**
     * 从数据库恢复对象
     */
    public static UserDevice restore(Long id, Long identityId, String deviceUniqueId, String clientType,
                                     String deviceName, String os, String browser, String ip, String userAgent,
                                     LocalDateTime loginTime, Integer status,
                                     LocalDateTime createTime, LocalDateTime updateTime) {
        UserDevice device = new UserDevice();
        device.id = id;
        device.identityId = identityId;
        device.deviceUniqueId = deviceUniqueId;
        device.clientType = clientType;
        device.deviceName = deviceName;
        device.os = os;
        device.browser = browser;
        device.ip = ip;
        device.userAgent = userAgent;
        device.loginTime = loginTime;
        device.status = status != null ? status : 1;
        device.setCreateTime(createTime);
        device.setUpdateTime(updateTime);
        return device;
    }

    /**
     * 更新设备信息（重新登录）
     * <p>
     * os / browser 一并按新 UA 重算：浏览器升级、换设备后 UA 会变，
     * 不重算的话列表里会一直是第一次登录时的版本号。
     */
    public void updateLoginInfo(String clientType, String ip, String userAgent) {
        this.clientType = TerminalType.normalize(clientType);
        this.ip = ip;
        this.userAgent = userAgent;
        this.resolveClientInfo(userAgent);
        this.loginTime = LocalDateTime.now();
        this.status = 1;
    }

    /**
     * 从 UA 解析出系统与浏览器展示名
     * <p>
     * 只用于展示，解析不出来是「未知」而不是 null。
     */
    private void resolveClientInfo(String userAgent) {
        UserAgentUtil.Client client = UserAgentUtil.parse(userAgent);
        this.os = client.os();
        this.browser = client.browser();
    }

	/**
     * 标记为离线
     */
    public void markOffline() {
        this.status = 0;
    }

    /**
     * 是否在线
     */
    public boolean isOnline() {
        return this.status != null && this.status == 1;
    }
}
