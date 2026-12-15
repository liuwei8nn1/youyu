package com.youyu.seckill.application.service;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.product.api.dto.ProductDetailDTO;
import com.youyu.seckill.application.dto.SeckillActivityRequest;
import com.youyu.seckill.api.constant.SeckillI18nKey;
import com.youyu.seckill.domain.model.SeckillActivity;
import com.youyu.seckill.domain.repository.ProductRepository;
import com.youyu.seckill.domain.repository.SeckillActivityRepository;
import com.youyu.seckill.domain.service.SeckillStockDomainService;
import com.youyu.seckill.interfaces.converter.SeckillActivityConverter;
import com.youyu.seckill.interfaces.vo.PublicSeckillActivityVO;
import com.youyu.seckill.interfaces.vo.SeckillActivityVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.i18n.AssertBusiness;

/**
 * 秒杀活动应用服务（应用层）
 * <p>
 * 职责：
 * 1. 编排秒杀活动的业务流程（商品回源 → 归属校验 → 落库 → 预热 Redis）
 * 2. 管理事务边界
 * 3. 协调领域服务、仓储与商品端口
 * <p>
 * 商户边界由 {@code SeckillActivityRepositoryImpl} 承担：查询天然带 {@code merchant_id}，
 * 越权访问表现为「活动不存在」，这里不再重复判断可见性。
 */
@Slf4j
@Service
public class SeckillActivityApplicationService {

    /** C 端秒杀列表最大返回条数 */
    private static final int PUBLIC_LIST_LIMIT = 20;

    @Resource
    private SeckillActivityRepository activityRepository;

    @Resource
    private SeckillStockDomainService stockDomainService;

    @Resource
    private ProductRepository productRepository;

    @Resource
    private OperLogPublisher operLogPublisher;

    /**
     * 活动分页列表（可见范围 = 当前商户边界：商户员工本店、平台员工自营 {@code 0}）
     * <p>
     * 剩余库存来自 Redis（预热后的实时值）：<b>整页一次 MGET</b>，不逐条读，
     * 否则页大小一放大就是几十次 RTT。
     */
    public Page<SeckillActivityVO> listPage(Page<?> page) {
        return toVOWithStock(activityRepository.listPage(page));
    }

    /**
     * 分页查询指定商户的活动（总台入口，只读）
     * <p>
     * 边界来自入参而不是登录身份：平台运营在总台查看入驻商户的活动时用，
     * 不影响平台自营（{@code 0}）的边界。权限由 {@code platform:seckill:view} 单独控制。
     *
     * @param page       分页参数
     * @param merchantId 目标商户ID（必须是入驻商户，{@code > 0}）
     */
    public Page<SeckillActivityVO> listPlatformPage(Page<?> page, Long merchantId) {
        // 声明作用域而不是关掉边界：租户插件照常追加 merchant_id = 入参商户
        return MerchantContextHolder.callAsMerchant(merchantId,
                () -> toVOWithStock(activityRepository.listPage(page)));
    }

    /**
     * 活动分页结果补上 Redis 里的实时剩余库存
     */
    private Page<SeckillActivityVO> toVOWithStock(Page<SeckillActivity> activityPage) {
        // 必须在 transform 之前取快照：transform 是原地替换 list 里的元素
        List<Long> productIds = CollectionUtil.toList(activityPage.getRecords(), SeckillActivity::getProductId);
        Map<Long, Long> stockMap = stockDomainService.getStocks(productIds);
        return activityPage.transform(activity -> {
            SeckillActivityVO vo = SeckillActivityConverter.INSTANCE.toVO(activity);
            // 未预热（Redis 无库存 Key）时按活动配置库存展示，真实扣减仍以 Redis 为准
            vo.setRemainingStock(stockMap.getOrDefault(activity.getProductId(),
                    activity.getStock().longValue()));
            return vo;
        });
    }

    /**
     * C 端秒杀列表：进行中 + 即将开始的活动
     * <p>
     * 只返回活动本身，商品名称等展示字段由前端用 {@code productId} 与商品列表拼接，
     * 避免这里逐条回源商品造成 N+1。
     */
    public List<PublicSeckillActivityVO> listPublic() {
        List<SeckillActivity> activities = activityRepository.listPublic(LocalDateTime.now(), PUBLIC_LIST_LIMIT);
        List<Long> productIds = CollectionUtil.toList(activities, SeckillActivity::getProductId);
        Map<Long, Long> stockMap = stockDomainService.getStocks(productIds);
        return activities.stream().map(activity -> {
            PublicSeckillActivityVO vo = new PublicSeckillActivityVO();
            vo.setId(String.valueOf(activity.getId()));
            vo.setProductId(String.valueOf(activity.getProductId()));
            vo.setStartTime(activity.getStartTime());
            vo.setEndTime(activity.getEndTime());
            vo.setStock(activity.getStock());
            vo.setRemainingStock(stockMap.getOrDefault(activity.getProductId(),
                    activity.getStock().longValue()));
            vo.setLimitPerUser(activity.getLimitPerUser());
            vo.setSeckillPrice(activity.getSeckillPrice());
            return vo;
        }).toList();
    }

    public SeckillActivityVO getById(Long id) {
        SeckillActivity activity = activityRepository.findById(id);
        AssertBusiness.assertNotNullWithCode(activity, GenericErrorCode.RESOURCE_NOT_FOUND, SeckillI18nKey.SECKILL_ACTIVITY_NOT_FOUND);
        SeckillActivityVO vo = SeckillActivityConverter.INSTANCE.toVO(activity);
        vo.setRemainingStock(stockDomainService.getStock(activity.getProductId()));
        return vo;
    }

    /**
     * 创建秒杀活动
     * <p>
     * 业务流程：商品回源（拿商户归属）→ 一个商品只允许一个活动 → 落库 → 预热 Redis 活动与库存。
     *
     * @param request 活动请求
     */
    @Transactional(rollbackFor = Exception.class)
    public void createActivity(SeckillActivityRequest request) {
        ProductDetailDTO product = requireAccessibleProduct(request.getProductId());

        SeckillActivity existing = activityRepository.findByProductId(request.getProductId());
        if (existing != null) {
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_ALREADY_EXISTS, SeckillI18nKey.SECKILL_ACTIVITY_PRODUCT_EXISTS);
        }

        SeckillActivity activity = SeckillActivity.create(
                product.getMerchantId(), request.getProductId(),
                request.getStartTime(), request.getEndTime(),
                request.getStock(), request.getLimitPerUser(), request.getSeckillPrice());
        activity.validate();

        try {
            activityRepository.save(activity);
        } catch (DuplicateKeyException e) {
            // 前面的 findByProductId 挡不住并发：两人同时创建时都会读不到，最终撞 uk_product_id。
            // 转成业务提示，别让唯一索引异常冒成 500
            log.warn("秒杀活动创建撞唯一索引，productId: {}", request.getProductId());
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_ALREADY_EXISTS, SeckillI18nKey.SECKILL_ACTIVITY_PRODUCT_EXISTS);
        }
        stockDomainService.cacheActivity(activity);
        // 新建活动才允许初始化库存（同商品旧 Key 残留也要覆盖，避免沿用上一场活动的余量）
        stockDomainService.resetStock(activity);
        // 多实例：让其它实例丢掉本商品的旧活动缓存
        stockDomainService.publishActivityInvalidation(activity.getProductId());

        log.info("秒杀活动创建成功，activityId: {}, productId: {}, merchantId: {}",
                activity.getId(), activity.getProductId(), activity.getMerchantId());

        publishOperLog("创建秒杀活动", activity, Map.of(
                "productId", String.valueOf(activity.getProductId()),
                "seckillPrice", String.valueOf(activity.getSeckillPrice()),
                "stock", String.valueOf(activity.getStock())));
    }

    /**
     * 更新秒杀活动
     * <p>
     * <b>活动一旦开始，商品 / 秒杀价 / 开始时间 / 每人限购就锁死</b>：改价会让同一场活动
     * 出现两个价格，改商品则旧商品的缓存语义直接坏掉，改限购等于中途改规则。
     * 库存是例外，允许<b>只增不减</b>——开卖后发现卖得好，补货是正常运营动作；
     * 减库存则会与 Redis 里已扣减的余量对不上，等于凭空吞掉别人的货。
     *
     * @param request 活动请求
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateActivity(SeckillActivityRequest request) {
        // id 不在 SeckillActivityRequest#validate() 的校验范围（创建时不传），这里必须自己挡；
        // 价格/库存/商品/时间已由 @CheckForm → validate() 保证非空，不再重复判空
        AssertParam.assertNotNull(request.getId(), SeckillI18nKey.SECKILL_ACTIVITY_ID_REQUIRED);

        SeckillActivity existing = activityRepository.findById(request.getId());
        AssertBusiness.assertNotNullWithCode(existing, GenericErrorCode.RESOURCE_NOT_FOUND, SeckillI18nKey.SECKILL_ACTIVITY_NOT_FOUND);

        boolean started = existing.isStarted();
        // 限购未传视为「不改」：新建走聚合根的默认值 1，更新保留库里原值。
        // 否则前端编辑不回填该字段时，既会被判成「改了限购」（已开始活动直接报锁死），
        // 也可能把 3 人限购悄悄改成 1
        Integer limitPerUser = request.getLimitPerUser() != null
                ? request.getLimitPerUser()
                : existing.getLimitPerUser();
        // 锁定校验放在回源商品之前：已开始的活动商品不可改，
        // 此时若先回源商品，商品被下架会先报「商品未上架」，把真正的「活动已开始」盖掉，
        // 连补库存都做不了
        assertStartedActivityLocked(existing, request, limitPerUser, started);

        boolean productChanged = !Objects.equals(existing.getProductId(), request.getProductId());
        Long merchantId = existing.getMerchantId();
        if (productChanged) {
            // 只有未开始的活动才可能换商品：换到已配置活动的商品要拒，并重新继承新商品的商户
            SeckillActivity sameProduct = activityRepository.findByProductId(request.getProductId());
            AssertBusiness.assertTrueWithCode(sameProduct == null || Objects.equals(sameProduct.getId(), existing.getId()), GenericErrorCode.RESOURCE_ALREADY_EXISTS,
                    SeckillI18nKey.SECKILL_ACTIVITY_PRODUCT_EXISTS);
            merchantId = requireAccessibleProduct(request.getProductId()).getMerchantId();
        }

        SeckillActivity activity = SeckillActivity.restore(
                existing.getId(), merchantId, request.getProductId(),
                request.getStartTime(), request.getEndTime(),
                request.getStock(), limitPerUser, request.getSeckillPrice(),
                existing.getCreateTime(), LocalDateTime.now(),
                // 版本号优先用前端回传（打开表单时的快照），没传则用本次请求内读到的值
                request.getVersion() != null ? request.getVersion() : existing.getVersion());
        activity.validate();

        activityRepository.update(activity);
        // 商品可能被替换（仅未开始时允许），旧商品的缓存必须清掉，避免旧商品还能按秒杀价下单
        if (productChanged) {
            stockDomainService.removeCachedActivity(existing.getProductId());
        }
        stockDomainService.cacheActivity(activity);
        applyStockChange(existing, activity, started);
        // 结束时间变了要重算库存 Key 的 TTL，否则延长后的活动会在「旧结束时间 + 24h」时丢掉库存
        if (!Objects.equals(existing.getEndTime(), activity.getEndTime())) {
            stockDomainService.refreshStockTtl(activity);
        }
        // 多实例：改价/改时间/换商品后，其它实例必须丢掉旧快照
        stockDomainService.publishActivityInvalidation(activity.getProductId());

        log.info("秒杀活动更新成功，activityId: {}, productId: {}, started: {}", activity.getId(), activity.getProductId(), started);

        // 秒杀价从 99 改成 9.9 这种事必须查得到是谁改的：记录变更前后的关键字段
        Map<String, Object> change = new LinkedHashMap<>();
        change.put("productId", String.valueOf(activity.getProductId()));
        change.put("beforePrice", String.valueOf(existing.getSeckillPrice()));
        change.put("afterPrice", String.valueOf(activity.getSeckillPrice()));
        change.put("beforeStock", String.valueOf(existing.getStock()));
        change.put("afterStock", String.valueOf(activity.getStock()));
        change.put("beforeEndTime", String.valueOf(existing.getEndTime()));
        change.put("afterEndTime", String.valueOf(activity.getEndTime()));
        publishOperLog(started ? "更新秒杀活动（已开始）" : "更新秒杀活动", activity, change);
    }

    /**
     * 活动已开始后的锁定校验：商品 / 秒杀价 / 开始时间 / 限购不可变，库存只能增加
     *
     * @param limitPerUser 解析后的限购（未传时已回落到库里的原值，避免把「没传」误判成「改了」）
     */
    private void assertStartedActivityLocked(SeckillActivity existing, SeckillActivityRequest request,
                                             Integer limitPerUser, boolean started) {
        if (!started) {
            return;
        }
        // seckill_price 列 NOT NULL，库里读到的一定有值，不做空值兜底
        boolean lockedChanged = !Objects.equals(existing.getProductId(), request.getProductId())
                || existing.getSeckillPrice().compareTo(request.getSeckillPrice()) != 0
                || !Objects.equals(existing.getStartTime(), request.getStartTime())
                || !Objects.equals(existing.getLimitPerUser(), limitPerUser);
        if (lockedChanged) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, SeckillI18nKey.SECKILL_ACTIVITY_STARTED_LOCKED);
        }
        if (request.getStock() < existing.getStock()) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, SeckillI18nKey.SECKILL_ACTIVITY_STOCK_DECREASE_LOCKED);
        }
    }

    /**
     * 把库存变更落到 Redis
     * <p>
     * 未开始：整体重置（还没卖出去，重置安全）；
     * 已开始：只按增量追加，<b>绝不覆盖</b>（覆盖会把已售出的量复活，直接超卖）。
     * <p>
     * 先更新库再改 Redis：Redis 写失败只会「少卖」，方向是安全的；反过来会超卖。
     * 两人同时给同一活动补货时各按自己读到的旧值算增量，所以库更新走乐观锁——
     * 后提交的那个直接失败，不会拿着过期的旧值去加一份错误的增量。
     */
    private void applyStockChange(SeckillActivity existing, SeckillActivity activity, boolean started) {
        if (!started) {
            if (!Objects.equals(existing.getStock(), activity.getStock())) {
                stockDomainService.resetStock(activity);
            }
            return;
        }
        int delta = activity.getStock() - existing.getStock();
        if (delta > 0) {
            stockDomainService.increaseStock(activity, delta);
            log.info("活动已开始，追加秒杀库存，activityId: {}, delta: {}", activity.getId(), delta);
        }
    }

    /**
     * 删除秒杀活动
     * <p>
     * 先删缓存再删库：缓存残留会让已删除的活动继续可下单。
     *
     * @param id 活动ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteActivity(Long id) {
        SeckillActivity activity = activityRepository.findById(id);
        AssertBusiness.assertNotNullWithCode(activity, GenericErrorCode.RESOURCE_NOT_FOUND, SeckillI18nKey.SECKILL_ACTIVITY_NOT_FOUND);

        stockDomainService.removeCachedActivity(activity.getProductId());
        activityRepository.delete(id);

        log.info("秒杀活动删除成功，activityId: {}, productId: {}", id, activity.getProductId());

        publishOperLog("删除秒杀活动", activity, Map.of("productId", String.valueOf(activity.getProductId())));
    }

    /**
     * 写操作日志（审计）
     * <p>
     * 商户归属显式取活动上的 {@code merchantId}：审计要落在活动所属商户名下，
     * 否则商户侧查自己的日志时看不到这条记录。
     */
    private void publishOperLog(String operation, SeckillActivity activity, Map<String, Object> params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("seckill")
                .operation(operation)
                .merchantId(activity.getMerchantId())
                .params(OperLogParams.of(params))
                .build());
    }

    /**
     * 回源商品并校验归属
     * <p>
     * <b>只能给本商户边界内的商品配活动</b>，平台自营（{@code 0}）也不例外：
     * 平台不替入驻商户建活动（要给别家配就由该商户自己的员工操作），
     * 这样「写入归属 = 登录身份」这一条不需要例外。
     * <p>
     * 商品回源走内部接口（跨商户查询），所以这里必须自己判归属，不能靠商品服务加条件。
     */
    private ProductDetailDTO requireAccessibleProduct(Long productId) {
        ProductDetailDTO product = productRepository.findById(productId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, SeckillI18nKey.SECKILL_PRODUCT_NOT_FOUND));

        Long currentMerchantId = MerchantContextHolder.currentMerchantId();
        AssertBusiness.assertTrueWithCode(currentMerchantId != null && Objects.equals(currentMerchantId, product.getMerchantId()), GenericErrorCode.RESOURCE_NOT_FOUND, SeckillI18nKey.SECKILL_PRODUCT_NOT_OWNED);
        return product;
    }
}
