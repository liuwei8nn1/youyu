package com.youyu.user.application.service;

import com.youyu.common.exception.GenericErrorCode;

import com.youyu.auth.api.client.AuthRoleFeignClient;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.AuthFailException;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.common.context.UserInfo;
import com.youyu.user.application.dto.CreateMerchantRequest;
import com.youyu.user.application.dto.UpdateMerchantRequest;
import com.youyu.user.api.constant.UserI18nKey;
import com.youyu.user.domain.model.Merchant;
import com.youyu.user.domain.repository.MerchantRepository;
import com.youyu.user.interfaces.converter.MerchantConverter;
import com.youyu.user.interfaces.vo.MerchantVO;
import com.youyu.user.interfaces.vo.ShopVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import jakarta.annotation.Resource;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 商户管理应用服务
 * <p>
 * <b>这里是商户数据边界的手工实现</b>，与租户插件的自动隔离互为补充：
 * <ul>
 *     <li>{@code merchant} 表是<b>全局主数据</b>——平台运营需要看到全部商户，
 *         且它本身没有 {@code merchant_id} 字段，所以刻意没有实现
 *         {@code MerchantScoped}，代价就是隔离必须在这里显式写出来。</li>
 *     <li>平台员工（{@code userType=STAFF} 且 {@code merchantId IS NULL}）：全权</li>
 *     <li>商户员工（{@code merchantId} 非空）：只能读写自己那一个商户，
 *         且<b>不能改营业状态</b>——那是平台的开关</li>
 *     <li>顾客：完全无权，走 {@link #getPublicShop} 这类公开只读接口</li>
 * </ul>
 * 所有校验都收敛到三个私有方法，避免新增接口时忘记加边界判断：
 * <ul>
 *     <li>{@link #requirePlatformStaff} —— 平台专属操作的前置校验</li>
 *     <li>{@link #loadForRead} —— 加载商户并做可见性校验（额外要求已登录）</li>
 *     <li>{@link #loadForWrite}</li>
 * </ul>
 */
@Slf4j
@Service
public class MerchantApplicationService {

    @Resource
    private MerchantRepository merchantRepository;
    @Resource
    private MerchantOnboardingService merchantOnboardingService;
    @Resource
    private AuthRoleFeignClient authRoleFeignClient;
    // ==================== 平台专属 ====================

    /**
     * 开通商户（仅平台）
     * <p>
     * 真正的编排在 {@link MerchantOnboardingService}：建商户 + 默认部门 + 默认岗位 +
     * 主账号档案 + 登录身份 + {@code MERCHANT_OWNER} 角色，任一步失败整体回滚。
     */
    @Transactional
    public Map<String, Long> createMerchant(CreateMerchantRequest request) {
        requirePlatformStaff(UserI18nKey.MERCHANT_ACTION_ONBOARD);
        return merchantOnboardingService.createMerchant(request);
    }

    /**
     * 修改商户资料
     * <p>
     * 商户员工只能改自己店铺的展示资料；营业状态与商户编码是平台字段，
     * 商户员工传了也不会生效（而不是直接报错，避免前端表单整体失败）。
     */
    @Transactional
    public void updateMerchant(UpdateMerchantRequest request) {
        Merchant merchant = loadForWrite(request.getId());

        boolean platform = UserContextHolder.getUserInfo().isPlatformStaff();

        if (platform) {
            if (StringUtils.hasText(request.getMerchantCode()) && !request.getMerchantCode().equals(merchant.getMerchantCode())) {
                if (merchantRepository.existsByCode(request.getMerchantCode())) {
                    throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.MERCHANT_CODE_EXISTS,  request.getMerchantCode());
                }
                // 单列更新：不跟着资料表单整行回写，避免把并发改动的其它平台字段一起覆盖
                merchantRepository.changeMerchantCode(merchant.getId(), request.getMerchantCode());
                merchant.setMerchantCode(request.getMerchantCode());
            }
            if (request.getStatus() != null && !request.getStatus().equals(merchant.getStatus())) {
                merchantRepository.changeStatus(merchant.getId(), request.getStatus());
                merchant.setStatus(request.getStatus());
            }
        } else if (request.getStatus() != null && !request.getStatus().equals(merchant.getStatus())) {
            log.warn("商户员工尝试修改营业状态已被忽略，merchantId: {}, 请求值: {}",
                    request.getId(), request.getStatus());
        }

        // 展示资料谁都能改自己家的
        merchant.updateInfo(
                request.getMerchantName(),
                request.getLogo(),
                request.getBanner(),
                request.getDescription(),
                request.getContactName(),
                request.getContactPhone(),
                null
        );

        merchantRepository.updateInfo(merchant, request.getVersion());
        log.info("商户资料更新成功，merchantId: {}", request.getId());
    }

    /**
     * 变更营业状态（仅平台）
     * <p>
     * 停业是平台的处罚手段，所以刻意不放在「修改资料」里。
     * 只写 status 一列：读出来再整行写回会把别人刚改的资料一起覆盖。
     */
    @Transactional
    public void changeStatus(Long merchantId, Integer status) {
        requirePlatformStaff(UserI18nKey.MERCHANT_ACTION_CHANGE_STATUS);

        merchantRepository.findById(merchantId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.MERCHANT_NOT_FOUND,  merchantId));

        if (!merchantRepository.changeStatus(merchantId, status)) {
            AssertBusiness.failWithCode(GenericErrorCode.CONFLICT, BaseI18nKey.COMMON_CONCURRENT_CONFLICT);
        }
        log.info("商户营业状态变更，merchantId: {}, status: {}", merchantId, status);
    }

    /**
     * 删除商户（仅平台）
     * <p>
     * 不级联清理业务历史（员工 / 商品 / 订单必须保留可追溯）；但要清理 <b>配置数据</b>：
     * 该商户的角色与功能上限只对这一家店有意义，商户删了它们就是孤儿。
     * 远程清理放在事务提交之后做：本地回滚时不能把角色先删了。
     * <p>
     * {@code merchantId = 0} 是「平台」特殊行，删了会让平台员工的 dept/post 悬空，直接拒绝。
     * 真要停业经营应该走 {@link #changeStatus}。
     */
    @Transactional
    public boolean deleteMerchant(Long merchantId) {
        requirePlatformStaff(UserI18nKey.MERCHANT_ACTION_DELETE);
        AssertParam.assertTrue(merchantId != null && merchantId > 0, UserI18nKey.MERCHANT_PLATFORM_NOT_DELETABLE,  merchantId);

        boolean removed = merchantRepository.removeById(merchantId);
        if (!removed) {
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.MERCHANT_NOT_FOUND,  merchantId);
        }
        scheduleMerchantConfigCleanup(merchantId);
        log.info("商户已删除，merchantId: {}", merchantId);
        return true;
    }

    /**
     * 事务提交后清理 auth 侧的角色与功能上限；失败只记日志，不回滚已完成的删除
     */
    private void scheduleMerchantConfigCleanup(Long merchantId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cleanupMerchantConfigQuietly(merchantId);
                }
            });
        } else {
            cleanupMerchantConfigQuietly(merchantId);
        }
    }

    private void cleanupMerchantConfigQuietly(Long merchantId) {
        try {
            Result<Void> result = authRoleFeignClient.deleteMerchantRoles(merchantId);
            if (!result.isSuccess()) {
                log.error("删除商户后清理角色失败，merchantId: {}, message: {}", merchantId, result.getMessage());
            }
        } catch (RuntimeException e) {
            log.error("删除商户后清理角色异常，merchantId: {}", merchantId, e);
        }
    }

    // ==================== 双方可用（商户员工只看自己） ====================

    /**
     * 查询商户列表
     * <p>
     * 商户员工调用时无视入参，强制只看自己那一个商户。
     * <p>
     * 平台员工走 SQL 分页：keyword / status 下推到 wrapper，count 由分页插件一并发出。
     * 商户表是全局主数据，只有平台运营会翻页，量级不大，多一次 count 无所谓。
     */
    public Page<MerchantVO> listMerchants(Page<?> page, String keyword, Integer status) {
        UserInfo userInfo = UserContextHolder.getUserInfo();
        if (userInfo.isCustomer()) {
            throw PermissionException.of(UserI18nKey.MERCHANT_LIST_FORBIDDEN);
        }

        if (userInfo.isMerchantStaff()) {
            // 商户员工没有「列表」的概念，直接返回自己那一家（入参分页在此无意义）
            Page<MerchantVO> single = new Page<>(1, 1);
            merchantRepository.findById(userInfo.getMerchantId())
                    .ifPresent(m -> single.setRecords(List.of(MerchantConverter.INSTANCE.toVO(m))));
            single.setTotal(1);
            return single;
        }

        Page<Merchant> merchantPage = merchantRepository.listPage(page, keyword, status);
        return merchantPage.transform(MerchantConverter.INSTANCE::toVO);
    }

    /**
     * 商户详情
     */
    public MerchantVO getMerchant(Long merchantId) {
        return MerchantConverter.INSTANCE.toVO(loadForRead(merchantId));
    }

    /**
     * 当前登录者自己所属的商户
     */
    public MerchantVO getMyMerchant() {
        UserInfo userInfo = UserContextHolder.getUserInfo();
        if (userInfo.isCustomer()) {
            throw PermissionException.of(UserI18nKey.MERCHANT_CUSTOMER_NO_MERCHANT);
        }
        return MerchantConverter.INSTANCE.toVO(loadForRead(userInfo.getMerchantId()));
    }

    // ==================== C 端公开只读 ====================

    /**
     * C 端店铺主页（无需登录也可访问）
     * <p>
     * 这里刻意用独立的 {@link ShopVO}，不返回联系人 / 联系电话。
     */
    public ShopVO getPublicShop(Long merchantId) {
        Merchant merchant = merchantRepository.findById(merchantId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.MERCHANT_NOT_FOUND, merchantId));
        return MerchantConverter.INSTANCE.toShop(merchant);
    }

    // ==================== 边界校验 ====================

    /**
     * 平台专属操作的前置校验
     */
    private void requirePlatformStaff(String actionKey) {
        if (!UserContextHolder.getUserInfo().isPlatformStaff()) {
            throw PermissionException.of(
                    UserI18nKey.MERCHANT_PLATFORM_STAFF_ONLY_ACTION,  actionKey);
        }
    }

    /**
     * 加载商户用于<b>读取</b>，顺带做可见性校验
     */
    private Merchant loadForRead(Long merchantId) {
        AssertParam.assertNotNull(merchantId, UserI18nKey.MERCHANT_ID_REQUIRED);
        Merchant merchant = merchantRepository.findById(merchantId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.MERCHANT_NOT_FOUND,  merchantId));

        UserInfo userInfo = UserContextHolder.getUserInfo();
        if (userInfo.isCustomer()) {
            throw PermissionException.of(UserI18nKey.MERCHANT_ACCESS_FORBIDDEN);
        }
        if (userInfo.isMerchantStaff() && !merchantId.equals(userInfo.getMerchantId())) {
            log.warn("商户员工越权访问被拒绝，operatorMerchantId: {}, targetMerchantId: {}",
                    userInfo.getMerchantId(), merchantId);
            throw PermissionException.of(UserI18nKey.MERCHANT_OTHER_DATA_FORBIDDEN);
        }
        return merchant;
    }

    /**
     * 加载商户用于<b>写入</b>，额外要求已登录
     */
    private Merchant loadForWrite(Long merchantId) {
        if (!UserContextHolder.isLogin()) {
            // 未登录是认证失败（401），不是「无权访问某个商户」（403）：前端据此决定是刷新 token 还是弹无权限
            throw AuthFailException.of(UserI18nKey.MERCHANT_LOGIN_REQUIRED);
        }
        return loadForRead(merchantId);
    }
}