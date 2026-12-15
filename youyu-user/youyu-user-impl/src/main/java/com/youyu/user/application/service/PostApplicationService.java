package com.youyu.user.application.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.cache.sync.core.CacheCleanHandler;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.support.EmbedFiller;
import com.youyu.user.application.converter.PostQueryConverter;
import com.youyu.user.application.dto.CreatePostRequest;
import com.youyu.user.application.dto.PostQueryRequest;
import com.youyu.user.application.dto.UpdatePostRequest;
import com.youyu.user.api.constant.UserI18nKey;
import com.youyu.user.domain.model.Merchant;
import com.youyu.user.domain.query.PostQuery;
import com.youyu.user.domain.model.Post;
import com.youyu.user.domain.repository.EmployeeRepository;
import com.youyu.user.domain.repository.MerchantRepository;
import com.youyu.user.domain.repository.PostRepository;
import com.youyu.user.interfaces.converter.PostConverter;
import com.youyu.user.interfaces.vo.PostVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 岗位应用服务
 * <p>
 * 岗位归属由当前登录者决定：商户员工建的岗位挂在本商户下，平台员工建的岗位
 * {@code merchant_id} 为 null。编码唯一性只在同一商户内成立。
 * <p>
 * 全量岗位列表走 JVM 本地缓存，写操作后通过 Redis MQ 广播清理各实例缓存。
 * 缓存 key 是 merchantId（0 表示平台），理由同 {@link DeptApplicationService}。
 */
@Slf4j
@Service
public class PostApplicationService implements CacheCleanHandler {

    /** 本地缓存：key=merchantId（0 表示平台），value=该视角下的全部岗位 */
    private static final Cache<Long, List<Post>> CACHE = Caffeine.newBuilder()
            .initialCapacity(8)
            .maximumSize(1024)
            .expireAfterAccess(1, TimeUnit.HOURS)
            .build();

    private static final String CACHE_TYPE = "user";
    private static final String CACHE_SUB_TYPE = "post";

    private final PostRepository postRepository;
    private final EmployeeRepository employeeRepository;
    private final MerchantRepository merchantRepository;
    private final ObjectProvider<CacheSyncPublisher> cacheSyncPublisherProvider;
    private final OperLogPublisher operLogPublisher;

    public PostApplicationService(PostRepository postRepository,
                                  EmployeeRepository employeeRepository,
                                  MerchantRepository merchantRepository,
                                  ObjectProvider<CacheSyncPublisher> cacheSyncPublisherProvider,
                                  OperLogPublisher operLogPublisher) {
        this.postRepository = postRepository;
        this.employeeRepository = employeeRepository;
        this.merchantRepository = merchantRepository;
        this.cacheSyncPublisherProvider = cacheSyncPublisherProvider;
        this.operLogPublisher = operLogPublisher;
    }

    /**
     * 创建岗位
     */
    @Transactional
    public Long createPost(CreatePostRequest request) {
        String code = request.getPostCode().trim().toUpperCase();
        if (postRepository.existsByCode(code)) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.POST_CODE_EXISTS,  code);
        }

        Post post = Post.create(UserContextHolder.getMerchantId(), code,
                request.getPostName(), request.getSortOrder(), request.getRemark());
        Long postId = postRepository.save(post);
        evictPostCache(post.getMerchantId());
        publishAudit("创建岗位", Map.of("postId", postId, "postCode", code));

        log.info("岗位创建成功，postId: {}, code: {}", postId, code);
        return postId;
    }

    /**
     * 更新岗位
     */
    @Transactional
    public void updatePost(UpdatePostRequest request) {
        Post post = postRepository.findById(request.getId())
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.POST_NOT_IN_MERCHANT));

        post.updateInfo(request.getPostName(), request.getSortOrder(), request.getStatus(), request.getRemark());
        postRepository.update(post);
        evictPostCache(post.getMerchantId());
        publishAudit("更新岗位", Map.of("postId", request.getId(), "postCode", post.getPostCode()));

        log.info("岗位更新成功，postId: {}", request.getId());
    }

    /**
     * 删除岗位
     */
    @Transactional
    public void deletePost(Long postId) {
        // 先判存在再判引用，报错信息才准确
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.POST_NOT_IN_MERCHANT));
        if (employeeRepository.existsByPostId(postId)) {
            throw ClientFaultException.of(UserI18nKey.POST_IN_USE);
        }

        postRepository.removeById(postId);
        evictPostCache(post.getMerchantId());
        publishAudit("删除岗位", Map.of("postId", postId, "postCode", post.getPostCode()));
        log.info("岗位删除成功，postId: {}", postId);
    }

    /**
     * 分页查询岗位
     * <p>
     * 平台员工可按商户筛选；商户员工的可见范围已由仓储层锁定在本商户，筛选参数直接忽略。
     */
    public Page<PostVO> listPosts(Page<?> page, PostQueryRequest request) {
        PostQuery query = PostQueryConverter.INSTANCE.toQuery(request);
        if (UserContextHolder.isMerchantScoped()) {
            query = new PostQuery(query.keyword(), query.status(), null, null);
        }
        Page<Post> postPage = postRepository.listPage(page, query);
        // 原地替换元素：不新建 Page、不新建 list
        Page<PostVO> result = postPage.transform(PostConverter.INSTANCE::toVO);
        fillMerchantNames(result.getList());
        return result;
    }

    /**
     * 全部岗位（下拉用）
     */
    public List<PostVO> listAllPosts() {
        List<PostVO> posts = PostConverter.INSTANCE.toVOList(listAllCached());
        fillMerchantNames(posts);
        return posts;
    }

    /**
     * 按当前身份读穿缓存：商户员工只缓存本商户视角，平台缓存全量视角（0）。
     */
    private List<Post> listAllCached() {
        long scope = scopeOf(UserContextHolder.getMerchantId());
        return CACHE.get(scope, key -> postRepository.listAll());
    }

    /**
     * 广播清理岗位缓存。平台视角（0）包含所有商户的岗位，任何商户变更都要同时清平台缓存。
     */
    private void evictPostCache(Long merchantId) {
        long scope = scopeOf(merchantId);
        CacheSyncPublisher publisher = cacheSyncPublisherProvider.getIfAvailable();
        if (publisher == null) {
            // 未启用缓存同步：只能清本机，其他实例靠 TTL 兜底
            CACHE.invalidate(scope);
            if (scope != 0L) {
                CACHE.invalidate(0L);
            }
            return;
        }
        publisher.publishCacheClean(CACHE_TYPE, CACHE_SUB_TYPE, String.valueOf(scope));
        if (scope != 0L) {
            publisher.publishCacheClean(CACHE_TYPE, CACHE_SUB_TYPE, "0");
        }
    }

    private static long scopeOf(Long merchantId) {
        return merchantId == null ? 0L : merchantId;
    }

    private void publishAudit(String operation, Object params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("user")
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
    }

    @Override
    public String supportType() {
        return CACHE_TYPE;
    }

    @Override
    public String supportSubType() {
        return CACHE_SUB_TYPE;
    }

    @Override
    public void cacheSync(String type, String subType, String cacheKey, Map<String, String> metadata) {
        CACHE.invalidate(Long.valueOf(cacheKey));
        log.debug("岗位缓存已清理: merchantId={}", cacheKey);
    }

    /**
     * 批量填充岗位所属商户名称；平台岗位的 merchantName 保持 null。
     * <p>
     * 只在平台视角回填：商户员工看到的岗位全部属于本商户，商户名对他是冗余信息，
     * 没必要为此多查一次商户表。跨商户辨识才是这个字段的唯一用途。
     */
    private void fillMerchantNames(List<PostVO> posts) {
        Long merchantId = UserContextHolder.getMerchantId();
        // 只有平台视角（merchantId=0）才有跨商户辨识需求；商户员工看到的岗位全属本商户
        if (posts == null || posts.isEmpty() || merchantId == null || merchantId != 0L) {
            return;
        }
        EmbedFiller.fill(posts, PostVO::getMerchantId,
                ids -> CollectionUtil.toHashMap(merchantRepository.findByIds(List.copyOf(ids)),
                        Merchant::getId, Merchant::getMerchantName),
                PostVO::setMerchantName);
    }

    /**
     * 岗位详情
     */
    public PostVO getPost(Long id) {
        Post post = postRepository.findById(id)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.POST_NOT_IN_MERCHANT));
        PostVO vo = PostConverter.INSTANCE.toVO(post);
        fillMerchantNames(List.of(vo));
        return vo;
    }
}
