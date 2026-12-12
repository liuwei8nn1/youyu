package com.youyu.auth.domain.repository;

import com.youyu.auth.domain.model.UserDevice;
import com.youyu.framework.datasource.mybatis.Page;

import java.util.List;
import java.util.Optional;

/**
 * 用户设备仓储接口
 */
public interface UserDeviceRepository {

    /**
     * 保存设备记录（新增或更新）
     */
    void save(UserDevice device);

    /**
     * 根据用户身份ID和设备唯一ID查询
     */
    Optional<UserDevice> findByIdentityIdAndDeviceUniqueId(Long identityId, String deviceUniqueId);

    /**
     * 根据ID查询设备
     */
    Optional<UserDevice> findById(Long id);

    /**
     * 查询用户的所有设备（按登录时间倒序）
     */
    List<UserDevice> findByIdentityIdOrderByLoginTimeDesc(Long identityId);

    default List<UserDevice> findOnlineByIdentityId(Long identityId){
        return this.findOnlineByIdentityId(identityId,null);
    }

    /**
     * 查询用户的在线设备
     */
    List<UserDevice> findOnlineByIdentityId(Long identityId, Long excludeDeviceId);

    /**
     * 更新登录信息（重新登录）
     * <p>
     * 只写登录行为产生的列（client_type / ip / user_agent / os / browser / login_time / status），
     * 不碰 device_name 这类用户自己维护的展示字段。
     */
    void updateLoginInfo(UserDevice device);

    /**
     * 删除设备记录
     */
    void delete(Long id);

    /**
     * 标记设备为离线
     */
    void markOffline(Long identityId,Integer userType, Long deviceId);

    /**
     * 判断某设备记录是否仍是在线状态
     * <p>
     * refresh 定时校验用：只查主键 + identity + status，不加载整行。
     */
    boolean isOnlineDevice(Long identityId, Long deviceId);

    /**
     * 分页查询在线设备（管理端「在线用户」）
     *
     * @param page          分页参数
     * @param identityIds   限定身份ID范围，为空表示不限（用于按账号名过滤后的二次筛选）
     * @param identityId    精确限定某个身份，可为空
     * @param clientTypes   限定终端细类 code，为空表示不限
     */
    Page<UserDevice> findOnlinePage(Page<?> page, List<Long> identityIds, Long identityId,
                                    List<String> clientTypes);
}
