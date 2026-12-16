package com.youyu.product.application.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.exception.RemoteFaultException;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.common.model.Result;
import com.youyu.product.api.constant.ProductI18nKey;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.order.api.client.OrderFeignClient;
import com.youyu.product.api.dto.ProductDetailDTO;
import com.youyu.product.application.dto.ProductQueryRequest;
import com.youyu.product.domain.model.*;
import com.youyu.product.domain.query.ProductQuery;
import com.youyu.product.domain.repository.*;
import com.youyu.product.domain.service.ProductDomainService;
import com.youyu.product.interfaces.converter.ProductConverter;
import com.youyu.product.interfaces.vo.ProductVO;
import com.youyu.product.interfaces.vo.PublicProductVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.annotation.Resource;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertParam;

@Slf4j
@Service
public class ProductApplicationService {

    @Resource
    private ProductDomainService productDomainService;
    @Resource
    private ProductRepository productRepository;
    @Resource
    private CategoryRepository categoryRepository;
    @Resource
    private PriceHistoryRepository priceHistoryRepository;
    @Resource
    private StockFlowRepository stockFlowRepository;
    @Resource
    private OperLogPublisher operLogPublisher;
    @Resource
    private OrderFeignClient orderFeignClient;
    /**
     * 分页查询商品（管理端列表）
     * <p>
     * 可见范围就是当前商户边界：商户员工看本商户、平台员工看平台自营（{@code merchant_id = 0}）。
     * 平台要看某个入驻商户的商品走 {@link #listPlatformPage}，那是总台的独立入口。
     */
    public Page<ProductVO> listPage(Page<?> page, ProductQueryRequest request) {
        ProductQuery query = new ProductQuery(request.getProductName(), request.getStatus());
        return productRepository.listPage(page, query).transform(ProductConverter.INSTANCE::toVO);
    }

    /**
     * 分页查询指定商户的商品（总台入口，只读）
     * <p>
     * 与 {@link #listPage} 的区别：这条按<b>入参指定的商户</b>取数，供平台运营在总台查看入驻商户的商品，
     * 不改变登录身份自己的边界（平台自营仍是 {@code 0}）。商户号来自入参而不是请求头，
     * 权限由 {@code platform:product:view} 单独控制，不占用商户侧的 {@code product:view}。
     *
     * @param page       分页参数
     * @param merchantId 目标商户ID，必须是入驻商户（{@code > 0}）
     * @param request    查询条件
     */
    public Page<ProductVO> listPlatformPage(Page<?> page, Long merchantId, ProductQueryRequest request) {
        ProductQuery query = new ProductQuery(request.getProductName(), request.getStatus());
        // 声明作用域而不是关掉边界：租户插件照常追加 merchant_id = 入参商户，写不进来也越不过去
        return MerchantContextHolder.callAsMerchant(merchantId,
                () -> productRepository.listPage(page, query).transform(ProductConverter.INSTANCE::toVO));
    }

    /**
     * C 端商品列表：只返回上架商品，不追加商户边界（公开数据）
     *
     * @param page    分页参数
     * @param keyword 商品名称关键词（模糊，可为空）
     */
    public Page<PublicProductVO> listPublicPage(Page<?> page, String keyword) {
        return productRepository.listPublicPage(page, keyword).transform(this::toPublicVO);
    }

    /**
     * C 端商品详情：不存在或已下架统一按「商品不存在」返回
     */
    public PublicProductVO getPublicProductDetail(Long productId) {
        return productRepository.findPublicById(productId)
                .map(this::toPublicVO)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, ProductI18nKey.PRODUCT_NOT_FOUND,  productId));
    }

    private PublicProductVO toPublicVO(Product product) {        PublicProductVO vo = new PublicProductVO();
        vo.setId(product.getId() == null ? null : String.valueOf(product.getId()));
        vo.setProductName(product.getProductName());
        vo.setDescription(product.getDescription());
        vo.setPrice(product.getPrice());
        vo.setStock(product.getStock());
        return vo;
    }

    public Product getProduct(Long productId) {
        return productRepository.findById(productId)
            .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, ProductI18nKey.PRODUCT_NOT_FOUND,  productId));
    }

    public boolean isSeckillProduct(Long productId) {
        Product product = getProduct(productId);
        return product.isInSeckillPeriod();
    }

    /**
     * 把库存设置为指定值（运营初始化/盘点）
     * <p>
     * 内部按差额走 {@link #adjustStock}，保证写出来的流水是「变更量」而不是一次覆盖。
     */
    @Transactional(rollbackFor = Exception.class)
    public void initProductStock(Long productId, Long stock) {
        Product product = getProduct(productId);
        long delta = stock - (product.getStock() == null ? 0L : product.getStock());
        if (delta == 0) {
            log.info("库存已是目标值，无需调整，productId: {}, stock: {}", productId, stock);
            return;
        }
        adjustStock(productId, (int) delta, "初始化/盘点设置库存");
    }

    /**
     * 查询商品库存（数据库为唯一真值）
     */
    public Long getProductStock(Long productId) {
        return getProduct(productId).getStock();
    }

    /**
     * 扣减数据库库存（下单扣减：普通订单与秒杀订单共用）
     * <p>
     * <b>幂等</b>：先把「出库流水」插进去占位，再扣库存，两步在同一个本地事务里。
     * 唯一键 {@code (order_no, flow_type, revert_time)} 保证同一订单只有一条
     * {@code revert_time = 0}（仍生效）的出库记录，插不进去就说明这单已经扣过——
     * 覆盖「远程扣减成功、调用方事务回滚或进程崩溃后消息重投」导致的重复扣减。
     * 扣减本身失败时事务回滚，占位的流水一并消失，重试可以正常再扣。
     * <p>
     * 库存不足直接抛业务异常，由全局异常处理器转成可读提示，不返回 false 让调用方猜。
     *
     * @param orderNo 订单号，写入库存流水并充当幂等键（同步补偿场景可为空，为空时不幂等）
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean deductStock(Long productId, Integer quantity, String orderNo) {
        // 只读一次商品：before_stock 与库存充足判断都基于它，多读一次会让流水失真
        Product product = getProduct(productId);

        // 库存流水是租户表，而内部接口跑在跨商户作用域里（调用方只给了 productId，
        // 没有商户身份）。落库前必须显式声明「代表商品所属商户写入」，
        // 否则自动填充拿不到归属直接拒绝插入——表现就是所有下单都 500。
        return MerchantContextHolder.callAsMerchant(product.getMerchantId(), () -> {
            // 先占位再扣。这里必须是普通 INSERT + 捕获唯一键冲突，不能用
            // ON DUPLICATE KEY UPDATE 的返回行数判断：Connector/J 默认带 CLIENT_FOUND_ROWS，
            // 重复行会被算成 1 行而不是 0 行，会把「已扣过」误判成「首次扣减」
            if (!stockFlowRepository.saveIfAbsent(
                    buildStockFlow(product, -quantity, StockFlow.FLOW_OUT, orderNo, "订单扣减"))) {
                log.info("订单库存已扣过，跳过重复扣减，productId: {}, orderNo: {}", productId, orderNo);
                return true;
            }
            productDomainService.deductStockFromDatabase(product, quantity);
            return true;
        });
    }

    /**
     * 回滚数据库库存（普通/秒杀订单超时取消、下单落库失败补偿）
     * <p>
     * <b>幂等</b>：回补就是把那条仍生效的出库流水打上 {@code revert_time}（毫秒）。
     * 改到 0 行说明已经回补过（或从没扣过），直接跳过，不会把库存加两次。
     * <p>
     * <b>仿的是「一买一退」，不是「再记一笔入库」</b>：取消状态记在原出库行上，不再追加 IN 行。
     * 因此对账口径是 {@code sum(change_quantity) where revert_time = 0}，
     * <b>不能全表直接求和</b>——取消行的金额仍是负数，但库存已经加回去了。
     */
    @Transactional(rollbackFor = Exception.class)
    public void rollbackStock(Long productId, Integer quantity, String orderNo) {
        if (!stockFlowRepository.revertOutFlow(orderNo)) {
            log.info("库存已回补过，跳过重复回补，productId: {}, orderNo: {}", productId, orderNo);
            return;
        }
        productRepository.rollbackStock(productId, quantity);
    }

    /**
     * 调整库存（运营补货/盘点，正数入库、负数出库）
     * <p>
     * 用 {@code stock = stock ± ?} 的原子 SQL 而不是「读出来改完再写回」：
     * 后者在两个运营同时操作时会丢更新。库存不允许被调成负数。
     */
    @Transactional(rollbackFor = Exception.class)
    public void adjustStock(Long productId, Integer delta, String remark) {
        AssertParam.assertTrue(delta != null && delta != 0, ProductI18nKey.STOCK_FLOW_CHANGE_NON_ZERO);
        Product product = getProduct(productId);
        long after = (product.getStock() == null ? 0L : product.getStock()) + delta;
        if (after < 0) {
            throw BusinessFaultException.withKey(GenericErrorCode.STOCK_INSUFFICIENT, ProductI18nKey.PRODUCT_STOCK_INSUFFICIENT, 
                    product.getStock(),  -delta);
        }

        if (delta > 0) {
            productRepository.rollbackStock(productId, delta);
        } else if (!productRepository.deductStock(productId, -delta)) {
            // 并发下库存被别处扣走：失败而不是硬写成负数
            throw BusinessFaultException.withKey(GenericErrorCode.CONFLICT, ProductI18nKey.PRODUCT_STOCK_DEDUCT_FAILED);
        }
        writeStockFlow(product, delta, delta > 0 ? StockFlow.FLOW_IN : StockFlow.FLOW_OUT, null, remark);

        log.info("库存调整成功，productId: {}, delta: {}, after: {}", productId, delta, after);
    }

    /**
     * 写库存流水
     * <p>
     * {@code beforeStock} 取调整前读到的值，{@code changeQuantity} 带符号（入库为正、出库为负），
     * 这样 {@code beforeStock + changeQuantity} 就是变更后库存，对账时不用再推。
     */
    private void writeStockFlow(Product product, int change, String flowType, String orderNo, String remark) {
        stockFlowRepository.save(buildStockFlow(product, change, flowType, orderNo, remark));
    }

    /**
     * 构造一条库存流水（入参为变更前读到的商品）
     */
    private StockFlow buildStockFlow(Product product, int change, String flowType, String orderNo, String remark) {
        String operator = UserContextHolder.isLogin() ? UserContextHolder.getUserInfo().getUsername() : "system";
        StockFlow flow = StockFlow.create(product.getMerchantId(), product.getId(), product.getStock(),
                change, flowType, orderNo, remark, operator);
        flow.validate();
        return flow;
    }

    @Transactional
    public Long createProduct(String productName, String description, BigDecimal price, Long stock) {
        log.info("开始创建商品，productName: {}", productName);

        // 一商品一商户：归属取当前商户边界。
        // 平台自营也是 0 号商户（可以上自己的商品）；平台不替入驻商户建商品，
        // 商品只能由该商户自己的员工创建（越权建到别家由 MybatisPlusMetaObjectHandler 拦）。
        Long merchantId = MerchantContextHolder.currentMerchantId();
        AssertParam.assertNotNull(merchantId, ProductI18nKey.PRODUCT_MERCHANT_REQUIRED);

        Product product = Product.create(productName, description, price, stock);
        product.setMerchantId(merchantId);
        product.validate();
        productRepository.save(product);

        log.info("商品创建成功，productId: {}, merchantId: {}", product.getId(), merchantId);

        // 初始库存也算一次入库：商品创建后库存就不再是 0，不记流水会对不上账
        if (product.getStock() != null && product.getStock() > 0) {
            StockFlow initFlow = StockFlow.create(product.getMerchantId(), product.getId(), 0L,
                    product.getStock().intValue(), StockFlow.FLOW_IN, null, "创建商品初始库存", 
                    UserContextHolder.getUserInfo().getUsername());
            stockFlowRepository.save(initFlow);
        }

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("productId", product.getId());
        params.put("productName", productName);
        params.put("price", price);
        params.put("stock", stock);
        operLogPublisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("创建商品")
                .params(OperLogParams.of(params))
                .build());

        return product.getId();
    }

    /**
     * 更新商品展示信息
     * <p>
     * <b>不动库存</b>：库存只由下单扣减、盘点调整的原子 SQL 维护。这里传给仓储的只有名称/描述/价格，
     * 版本号来自前端回传（详情接口的 {@code version}）；没传时用本次请求内读到的值兜底，
     * 保护窗口从「分钟级」缩到「单请求毫秒级」，但至少能挡住「读完之后、写之前被人改掉」。
     *
     * @param version 前端回传的版本号，可为空
     */
    @Transactional
    public void updateProduct(Long productId, String productName, String description, BigDecimal price, Integer version) {
        log.info("开始更新商品，productId: {}, version: {}", productId, version);

        Product product = productRepository.findById(productId)
            .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, ProductI18nKey.PRODUCT_NOT_FOUND,  productId));

        if (price != null && !price.equals(product.getPrice())) {
            // 商户归属从商品继承：平台员工改价时上下文没有 merchantId，
            // 若不显式带上就会插入 NULL，违反 yy_price_history.merchant_id NOT NULL
            PriceHistory priceHistory = PriceHistory.create(
                product.getMerchantId(), productId, product.getPrice(), price, "商品更新", "system"
            );
            priceHistoryRepository.save(priceHistory);
        }

        product.updateInfo(productName, description, price);
        productRepository.updateInfo(product, version);

        log.info("商品更新成功，productId: {}", productId);

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("productId", productId);
        params.put("productName", productName);
        params.put("description", description);
        params.put("price", price);
        operLogPublisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("更新商品")
                .merchantId(product.getMerchantId())
                .params(OperLogParams.of(params))
                .build());
    }

    @Transactional
    public void putOnShelf(Long productId) {
        log.info("开始上架商品，productId: {}", productId);

        Product product = productRepository.findById(productId)
            .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, ProductI18nKey.PRODUCT_NOT_FOUND,  productId));

        // 条件更新的「原状态」必须在领域方法改值之前取
        Integer fromStatus = product.getStatus();
        product.putOnShelf();
        changeStatus(product, fromStatus);

        log.info("商品上架成功，productId: {}", productId);
    }

    @Transactional
    public void takeOffShelf(Long productId) {
        log.info("开始下架商品，productId: {}", productId);

        Product product = productRepository.findById(productId)
            .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, ProductI18nKey.PRODUCT_NOT_FOUND,  productId));

        Integer fromStatus = product.getStatus();
        product.takeOffShelf();
        changeStatus(product, fromStatus);

        log.info("商品下架成功，productId: {}", productId);
    }

    @Transactional
    public void deleteProduct(Long productId) {
        log.info("开始删除商品，productId: {}", productId);

        Product product = productRepository.findById(productId)
            .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, ProductI18nKey.PRODUCT_NOT_FOUND,  productId));

        // 还有未完成订单（待支付/已支付/已发货）时不允许删：删了以后支付、发货都找不到商品，
        // 订单只能变成死单。历史已取消/已完成订单不受影响（有商品名与单价快照）
        Result<Long> countResult = orderFeignClient.countUnfinishedByProduct(productId);
        if (countResult == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!countResult.isSuccess()) {
            // 订单服务异常时 fail closed：宁可删不掉，也不能删出一个被未完成订单引用的商品。
            // 但这是依赖故障（5xx），不是「用户操作不对」——用业务拒绝（200）会把订单服务挂掉藏起来
            log.error("查询未完成订单失败，无法确认商品可删，productId: {}, code: {}, message: {}",
                    productId, countResult.getCode(), countResult.getMessage());
            throw RemoteFaultException.passThrough(countResult);
        }
        if (countResult.getData() != null && countResult.getData() > 0) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, ProductI18nKey.PRODUCT_HAS_UNFINISHED_ORDERS,  countResult.getData());
        }

        // 逻辑删除也走状态条件更新：整行回写同样会把并发扣减的库存恢复成旧值
        Integer fromStatus = product.getStatus();
        product.markAsDeleted();
        changeStatus(product, fromStatus);

        log.info("商品删除成功，productId: {}", productId);

        operLogPublisher.publish(OperLogMessage.builder()
                .module("product")
                .operation("删除商品")
                .merchantId(product.getMerchantId())
                .params(OperLogParams.of(Map.of("productId", productId)))
                .build());
    }

    /**
     * 按原状态条件更新商品状态，0 行即判冲突
     * <p>
     * {@code fromStatus} 必须在领域方法改值之前取好，否则「原状态」会等于目标状态，条件永远命中。
     * 冲突不让重试、不让覆盖：另一个人刚改过状态，让他刷新看到最新值再决定，是唯一正确的做法。
     */
    private void changeStatus(Product product, Integer fromStatus) {
        if (!productRepository.changeStatus(product.getId(), fromStatus, product.getStatus())) {
            log.warn("商品状态已被他人修改，拒绝覆盖，productId: {}, 期望原状态: {}",
                    product.getId(), fromStatus);
            AssertBusiness.failWithCode(GenericErrorCode.CONFLICT, BaseI18nKey.COMMON_CONCURRENT_CONFLICT);
        }
    }

    @Transactional
    public Long createCategory(String categoryName, Long parentId, Integer level, Integer sortOrder) {
        log.info("开始创建商品分类，categoryName: {}, parentId: {}", categoryName, parentId);

        Category category;
        if (parentId == null || parentId == 0) {
            category = Category.createRoot(categoryName, sortOrder);
        } else {
            category = Category.createChild(categoryName, parentId, level, sortOrder);
        }

        category.validate();
        categoryRepository.save(category);

        log.info("商品分类创建成功，categoryId: {}", category.getId());
        return category.getId();
    }

    public List<Category> getCategoryTree() {
        return categoryRepository.findCategoryTree();
    }

    public List<PriceHistory> getPriceHistory(Long productId, Integer limit) {
        return priceHistoryRepository.findByProductId(productId, limit != null ? limit : 10);
    }

    public List<StockFlow> getStockFlow(Long productId, Integer limit) {
        return stockFlowRepository.findByProductId(productId, limit != null ? limit : 10);
    }

    /**
     * 查询商品详情(供其他微服务调用)
     *
     * @param productId 商品ID
     * @return 商品详情DTO
     */
    public ProductDetailDTO getProductDetail(Long productId) {
        log.info("查询商品详情，productId: {}", productId);

        Product product = productRepository.findById(productId)
            .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, ProductI18nKey.PRODUCT_NOT_FOUND,  productId));

        // 检查商品是否已删除
        if (product.isDeleted()) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, ProductI18nKey.PRODUCT_DELETED,  productId);
        }
        
        // 检查商品是否上架
        if (!product.isOnShelf()) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, ProductI18nKey.PRODUCT_NOT_ON_SHELF,  productId);
        }
        
        // 转换为 DTO
        ProductDetailDTO dto = new ProductDetailDTO();
        dto.setProductId(product.getId());
        dto.setMerchantId(product.getMerchantId());
        dto.setProductName(product.getProductName());
        dto.setPrice(product.getPrice());
        dto.setStock(product.getStock());
        dto.setStatus(product.getStatus());
        dto.setSeckill(product.getSeckill());
        
        log.info("商品详情查询成功，productId: {}, productName: {}", productId, product.getProductName());
        return dto;
    }
}
