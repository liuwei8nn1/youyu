package com.youyu.user.application.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.common.exception.PermissionException;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.context.UserInfo;
import com.youyu.user.domain.model.Merchant;
import com.youyu.user.domain.repository.MerchantRepository;
import com.youyu.user.interfaces.converter.MerchantConverter;
import com.youyu.user.interfaces.vo.MerchantVO;
import com.youyu.user.interfaces.vo.ShopVO;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 商户管理应用服务
 * <p>
 * <b>这里是商户数据边界的手工实现</b>，与 {@code MerchantScopedRepositoryImpl} 的自动隔离互为补充：
 * <ul>
 *     <li>{@code merchant} 表是<b>全局主数据</b>——平台运营需要看到全部商户，
 *         且它本身没有 {@code merchant_id} 字段，所以刻意没有继承
 *         {@code MerchantScopedRepositoryImpl}，代价就是隔离必须在这里显式写出来。</li>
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
@RequiredArgsConstructor
public class MerchantApplicationService {

    private final MerchantRepository merchantRepository;

    // ==================== 平台专属 ====================

    /**
     * 开通商户（仅平台）
     */
    @Transactional
    public Long createMerchant(CreateMerchantRequest request) {
        requirePlatformStaff("开通商户");

        if (merchantRepository.existsByCode(request.getMerchantCode())) {
            throw new IllegalArgumentException("商户编码已存在: " + request.getMerchantCode());
        }

        Merchant merchant = Merchant.create(
                request.getMerchantName(),
                request.getMerchantCode(),
                request.getDescription(),
                request.getContactName(),
                request.getContactPhone()
        );
        if (request.getLogo() != null) {
            merchant.setLogo(request.getLogo());
        }
        if (request.getBanner() != null) {
            merchant.setBanner(request.getBanner());
        }
        // 允许开户时不立即营业（比如等资质审核）
        if (request.getStatus() != null) {
            merchant.setStatus(request.getStatus());
        }

        Long merchantId = merchantRepository.save(merchant);
        log.info("商户开通成功，merchantId: {}, code: {}", merchantId, request.getMerchantCode());
        return merchantId;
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
                    throw new IllegalArgumentException("商户编码已存在: " + request.getMerchantCode());
                }
                merchant.setMerchantCode(request.getMerchantCode());
            }
            if (request.getStatus() != null) {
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

        merchantRepository.update(merchant);
        log.info("商户资料更新成功，merchantId: {}", request.getId());
    }

    /**
     * 变更营业状态（仅平台）
     * <p>
     * 停业是平台的处罚手段，所以刻意不放在「修改资料」里。
     */
    @Transactional
    public void changeStatus(Long merchantId, Integer status) {
        requirePlatformStaff("变更商户营业状态");

        Merchant merchant = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("商户不存在: " + merchantId));

        merchant.setStatus(status);
        merchantRepository.update(merchant);
        log.info("商户营业状态变更，merchantId: {}, status: {}", merchantId, status);
    }

    /**
     * 删除商户（仅平台）
     * <p>
     * 不做级联清理——商户名下还有员工、商品、订单，历史数据必须保留可追溯。
     * 真要停业经营应该走 {@link #changeStatus}。
     */
    @Transactional
    public boolean deleteMerchant(Long merchantId) {
        requirePlatformStaff("删除商户");

        boolean removed = merchantRepository.removeById(merchantId);
        if (!removed) {
            throw new IllegalArgumentException("商户不存在: " + merchantId);
        }
        log.info("商户已删除，merchantId: {}", merchantId);
        return true;
    }

    // ==================== 双方可用（商户员工只看自己） ====================

    /**
     * 查询商户列表
     * <p>
     * 商户员工调用时无视入参，强制只看自己那一个商户。
     * <p>
     * <b>注意：分页与状态过滤是在内存里做的</b>，不是 SQL LIMIT。商户数量级只有几十，
     * 这样够用且省掉一个 count 查询；真要上万必须把 status 下推到 wrapper 并走 selectPage。
     */
    public Page<MerchantVO> listMerchants(long pageNum, long pageSize, String keyword, Integer status) {
        UserInfo userInfo = UserContextHolder.getUserInfo();
        if (userInfo.isCustomer()) {
            throw new PermissionException("无权查询商户列表");
        }

        if (userInfo.isMerchantStaff()) {
            // 商户员工没有「列表」的概念，直接返回自己那一家（pageNum/pageSize 在此无意义）
            Page<MerchantVO> page = new Page<>(1, 1);
            merchantRepository.findById(userInfo.getMerchantId())
                    .ifPresent(m -> page.setRecords(List.of(MerchantConverter.INSTANCE.toVO(m))));
            page.setTotal(1);
            return page;
        }

        Page<MerchantVO> page = new Page<>(pageNum, pageSize);
        List<Merchant> merchants = merchantRepository.findByNameLike(keyword).stream()
                .filter(m -> status == null || status.equals(m.getStatus()))
                .toList();
        page.setRecords(merchants.stream().map(MerchantConverter.INSTANCE::toVO).toList());
        page.setTotal(merchants.size());
        return page;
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
            throw new PermissionException("顾客不属于任何商户");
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
                .orElseThrow(() -> new IllegalArgumentException("店铺不存在: " + merchantId));
        return MerchantConverter.INSTANCE.toShop(merchant);
    }

    // ==================== 边界校验 ====================

    /**
     * 平台专属操作的前置校验
     */
    private void requirePlatformStaff(String action) {
        if (!UserContextHolder.getUserInfo().isPlatformStaff()) {
            throw new PermissionException("仅平台员工可" + action);
        }
    }

    /**
     * 加载商户用于<b>读取</b>，顺带做可见性校验
     */
    private Merchant loadForRead(Long merchantId) {
        if (merchantId == null) {
            throw new IllegalArgumentException("商户ID不能为空");
        }
        Merchant merchant = merchantRepository.findById(merchantId)
                .orElseThrow(() -> new IllegalArgumentException("商户不存在: " + merchantId));

        UserInfo userInfo = UserContextHolder.getUserInfo();
        if (userInfo.isCustomer()) {
            throw new PermissionException("无权访问该商户");
        }
        if (userInfo.isMerchantStaff() && !merchantId.equals(userInfo.getMerchantId())) {
            log.warn("商户员工越权访问被拒绝，operatorMerchantId: {}, targetMerchantId: {}",
                    userInfo.getMerchantId(), merchantId);
            throw new PermissionException("无权访问其他商户的数据");
        }
        return merchant;
    }

    /**
     * 加载商户用于<b>写入</b>，额外要求已登录
     */
    private Merchant loadForWrite(Long merchantId) {
        if (!UserContextHolder.isLogin()) {
            throw new PermissionException("请先登录");
        }
        return loadForRead(merchantId);
    }

    // ==================== 请求对象 ====================

    @Data
    public static class CreateMerchantRequest {
        private String merchantName;
        private String merchantCode;
        private String logo;
        private String banner;
        private String description;
        private String contactName;
        private String contactPhone;
        /** 状态: 0-停业, 1-营业；不传默认营业 */
        private Integer status;
    }

    @Data
    public static class UpdateMerchantRequest {
        private Long id;
        private String merchantName;
        /** 商户编码：仅平台可改 */
        private String merchantCode;
        private String logo;
        private String banner;
        private String description;
        private String contactName;
        private String contactPhone;
        /** 营业状态：仅平台可改 */
        private Integer status;
    }
}
