package com.youyu.auth.application.service;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.auth.domain.model.Menu;
import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.domain.repository.MenuRepository;
import com.youyu.auth.domain.repository.MerchantMenuRepository;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.context.UserType;
import com.youyu.common.enums.RoleScope;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 商户功能权限应用服务（平台侧）
 * <p>
 * 维护 {@code yy_merchant_menu}：这家店能用哪些菜单，是商户角色的<b>上限</b>。
 * <p>
 * <b>为什么改上限而不是直接改商户角色</b>：
 * <ul>
 *   <li>商户可能自建了多个角色，逐个改容易漏，漏一个等于没减；</li>
 *   <li>改上限只动一行，所有角色立即生效；</li>
 *   <li>可逆——以后恢复功能只需把菜单加回来，商户自己的角色配置一行没动。</li>
 * </ul>
 * 鉴权时的交集在 {@code MenuApplicationService.merchantCappedMenuIds} 里做。
 */
@Slf4j
@Service
public class MerchantMenuApplicationService {

    @Resource
    private MenuRepository menuRepository;
    @Resource
    private MerchantMenuRepository merchantMenuRepository;
    @Resource
    private UserIdentityRepository userIdentityRepository;
    @Resource
    private OperLogPublisher operLogPublisher;
    // @Lazy 断环：与 RoleApplicationService 同理
    @Resource
    @Lazy
    private CacheSyncPublisher cacheSyncPublisher;

    /**
     * 查询某商户当前可用的菜单ID
     */
    public List<Long> getMerchantMenuIds(Long merchantId) {
        assertMerchantId(merchantId);
        return merchantMenuRepository.findMenuIdsByMerchantId(merchantId);
    }

    /**
     * 查询平台可配置的菜单全集（B 端 + 「平台与商户」档）
     * <p>
     * 平台专属菜单（scope=1）不出现：那不是卖给商户的功能。
     */
    public List<Menu> listConfigurableMenus() {
        return menuRepository.listAll().stream()
                .filter(menu -> Integer.valueOf(UserType.STAFF.getValue()).equals(menu.getTargetUserType()))
                .filter(menu -> RoleScope.merchantVisible(menu.getScope()))
                .filter(menu -> menu.getStatus() == null || menu.getStatus() == 1)
                .collect(Collectors.toList());
    }

    /**
     * 全量替换某商户的可用菜单
     * <p>
     * 不允许清空：一家店一个菜单都没有，主账号登录就是空白后台，等于把店废了。
     *
     * @param merchantId 商户ID（正整数）
     * @param menuIds    目标菜单ID列表
     */
    @Transactional
    public void saveMerchantMenus(Long merchantId, List<Long> menuIds) {
        assertMerchantId(merchantId);

        List<Long> targetIds = menuIds == null ? Collections.emptyList()
                : menuIds.stream().filter(Objects::nonNull).distinct().collect(Collectors.toList());
        if (targetIds.isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_MERCHANT_MENU_KEEP_ONE));
        }

        // 只能配「平台与商户」档的 B 端菜单，平台专属菜单不在可售范围内
        Set<Long> configurableIds = listConfigurableMenus().stream()
                .map(Menu::getId)
                .collect(Collectors.toSet());
        List<Long> illegal = targetIds.stream()
                .filter(id -> !configurableIds.contains(id))
                .collect(Collectors.toList());
        if (!illegal.isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_MENU_OUT_OF_CONFIGURABLE, illegal));
        }

        List<Long> before = merchantMenuRepository.findMenuIdsByMerchantId(merchantId);
        merchantMenuRepository.deleteByMerchantId(merchantId);
        merchantMenuRepository.batchInsert(merchantId, targetIds);

        // 上限变了，该商户所有员工的权限缓存必须立刻失效，
        // 否则最长要等缓存 TTL 才生效（缓存 key 是 userId:userType，只能按身份逐条清）
        evictMerchantPermissionCache(merchantId);

        Set<Long> added = new LinkedHashSet<>(targetIds);
        added.removeAll(before);
        Set<Long> removed = new LinkedHashSet<>(before);
        removed.removeAll(targetIds);
        publishAudit("配置商户功能权限", Map.of(
                "merchantId", merchantId,
                "total", targetIds.size(),
                "added", added,
                "removed", removed));
        log.info("商户 {} 功能权限已更新，共 {} 条，新增 {}，移除 {}",
                merchantId, targetIds.size(), added.size(), removed.size());
    }

    private void evictMerchantPermissionCache(Long merchantId) {
        List<UserIdentity> identities = userIdentityRepository.findByMerchantId(
                merchantId, UserType.STAFF.getValue());
        for (UserIdentity identity : identities) {
            if (identity.getUserId() == null) {
                continue;
            }
            cacheSyncPublisher.publishCacheClean("auth", "permission",
                    identity.getUserId() + ":" + identity.getUserType());
        }
        log.info("商户 {} 的权限缓存已失效，涉及 {} 个账号", merchantId, identities.size());
    }

    /**
     * 只接受真实商户（正整数）
     * <p>
     * {@code 0} 是「平台」这一特殊行：平台员工不受功能上限约束，
     * 「平台能用哪些菜单」这个概念本身不存在，所以直接拒绝而不是当空集处理。
     */
    private void assertMerchantId(Long merchantId) {
        if (merchantId == null || merchantId <= 0) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_MERCHANT_NOT_CONFIGURABLE, merchantId));
        }
    }

    private void publishAudit(String operation, Object params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("auth")
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
    }
}
