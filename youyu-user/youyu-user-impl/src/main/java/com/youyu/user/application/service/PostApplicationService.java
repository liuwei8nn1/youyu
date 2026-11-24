package com.youyu.user.application.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.user.application.dto.CreatePostRequest;
import com.youyu.user.application.dto.UpdatePostRequest;
import com.youyu.user.domain.model.Merchant;
import com.youyu.user.domain.model.Post;
import com.youyu.user.domain.repository.EmployeeRepository;
import com.youyu.user.domain.repository.MerchantRepository;
import com.youyu.user.domain.repository.PostRepository;
import com.youyu.user.infrastructure.persistence.entity.PostDO;
import com.youyu.user.interfaces.converter.PostConverter;
import com.youyu.user.interfaces.vo.PostVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 岗位应用服务
 * <p>
 * 岗位归属由当前登录者决定：商户员工建的岗位挂在本商户下，平台员工建的岗位
 * {@code merchant_id} 为 null。编码唯一性只在同一商户内成立。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PostApplicationService {

    private final PostRepository postRepository;
    private final EmployeeRepository employeeRepository;
    private final MerchantRepository merchantRepository;

    /**
     * 创建岗位
     */
    @Transactional
    public Long createPost(CreatePostRequest request) {
        String code = request.getPostCode().trim().toUpperCase();
        if (postRepository.existsByCode(code)) {
            throw new IllegalArgumentException("岗位编码已存在: " + code);
        }

        Post post = Post.create(UserContextHolder.getMerchantId(), code,
                request.getPostName(), request.getSortOrder(), request.getRemark());
        Long postId = postRepository.save(post);

        log.info("岗位创建成功，postId: {}, code: {}", postId, code);
        return postId;
    }

    /**
     * 更新岗位
     */
    @Transactional
    public void updatePost(UpdatePostRequest request) {
        Post post = postRepository.findById(request.getId())
                .orElseThrow(() -> new IllegalArgumentException("岗位不存在或不属于当前商户"));

        post.updateInfo(request.getPostName(), request.getSortOrder(), request.getStatus(), request.getRemark());
        postRepository.update(post);

        log.info("岗位更新成功，postId: {}", request.getId());
    }

    /**
     * 删除岗位
     */
    @Transactional
    public void deletePost(Long postId) {
        // 先判存在再判引用，报错信息才准确
        postRepository.findById(postId)
                .orElseThrow(() -> new IllegalArgumentException("岗位不存在或不属于当前商户"));
        if (employeeRepository.existsByPostId(postId)) {
            throw new IllegalArgumentException("岗位已被员工引用，不能删除");
        }

        postRepository.removeById(postId);
        log.info("岗位删除成功，postId: {}", postId);
    }

    /**
     * 分页查询岗位
     * <p>
     * 平台员工可按商户筛选；商户员工的可见范围已由仓储层锁定在本商户，筛选参数直接忽略。
     */
    public Page<PostVO> listPosts(Page<PostDO> page, String keyword, Integer status,
                                  Long merchantId, Boolean platformOnly) {
        if (UserContextHolder.getMerchantId() != null) {
            merchantId = null;
            platformOnly = null;
        }
        Page<Post> postPage = postRepository.listPage(page, keyword, status, merchantId, platformOnly);
        Page<PostVO> result = new Page<>(postPage.getCurrent(), postPage.getSize(), postPage.getTotal());
        List<PostVO> records = PostConverter.INSTANCE.toVOList(postPage.getRecords());
        fillMerchantNames(records);
        result.setRecords(records);
        return result;
    }

    /**
     * 全部岗位（下拉用）
     */
    public List<PostVO> listAllPosts() {
        List<PostVO> posts = PostConverter.INSTANCE.toVOList(postRepository.listAll());
        fillMerchantNames(posts);
        return posts;
    }

    /**
     * 批量填充岗位所属商户名称；平台岗位的 merchantName 保持 null。
     * <p>
     * 只在平台视角回填：商户员工看到的岗位全部属于本商户，商户名对他是冗余信息，
     * 没必要为此多查一次商户表。跨商户辨识才是这个字段的唯一用途。
     */
    private void fillMerchantNames(List<PostVO> posts) {
        if (posts == null || posts.isEmpty()) {
            return;
        }
        if (UserContextHolder.getMerchantId() != null) {
            return;
        }
        List<Long> merchantIds = posts.stream()
                .map(PostVO::getMerchantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (merchantIds.isEmpty()) {
            return;
        }
        Map<Long, String> nameMap = new HashMap<>();
        for (Merchant merchant : merchantRepository.findByIds(merchantIds)) {
            nameMap.put(merchant.getId(), merchant.getMerchantName());
        }
        posts.forEach(post -> post.setMerchantName(nameMap.get(post.getMerchantId())));
    }

    /**
     * 岗位详情
     */
    public PostVO getPost(Long id) {
        Post post = postRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("岗位不存在或不属于当前商户"));
        PostVO vo = PostConverter.INSTANCE.toVO(post);
        fillMerchantNames(List.of(vo));
        return vo;
    }
}
