package com.youyu.user.interfaces.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.common.context.UserType;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.user.application.dto.CreatePostRequest;
import com.youyu.user.application.dto.PostQueryRequest;
import com.youyu.user.application.dto.UpdatePostRequest;
import com.youyu.user.application.service.PostApplicationService;
import com.youyu.user.interfaces.vo.PostVO;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import jakarta.annotation.Resource;

/**
 * 岗位管理控制器
 * <p>
 * 每个方法都显式声明 {@code userType = UserType.STAFF}：
 * {@code PermissionCheckAspect} 找到方法级注解后类级完全不参与，
 * 只写 {@code @Permission("post:view")} 会丢掉员工身份校验。
 */
@Slf4j
@RestController
@RequestMapping("/post")
public class PostController {

    @Resource
    private PostApplicationService postApplicationService;
    @GetMapping("/list")
    @Permission(value = "post:view", userType = UserType.STAFF)
    public Result<Page<PostVO>> listPosts(ProxyRequest q, PostQueryRequest query) {
        Page<?> page = q.getPage();
        return Result.success(postApplicationService.listPosts(page, query));
    }

    @GetMapping("/all")
    @Permission(value = "post:view", userType = UserType.STAFF)
    public Result<List<PostVO>> listAllPosts() {
        return Result.success(postApplicationService.listAllPosts());
    }

    @GetMapping("detail")
    @Permission(value = "post:view", userType = UserType.STAFF)
    public Result<PostVO> getPost(@RequestParam("id") Long id) {
        return Result.success(postApplicationService.getPost(id));
    }

    @PostMapping("/create")
    @Permission(value = "post:create", userType = UserType.STAFF)
    public Result<Long> createPost(@Valid @RequestBody CreatePostRequest request) {
        return Result.success(postApplicationService.createPost(request));
    }

    @PostMapping("/update")
    @Permission(value = "post:update", userType = UserType.STAFF)
    public Result<Void> updatePost(@Valid @RequestBody UpdatePostRequest request) {
        postApplicationService.updatePost(request);
        return Result.success();
    }

    @PostMapping("/delete")
    @Permission(value = "post:delete", userType = UserType.STAFF)
    public Result<Void> deletePost(@RequestParam(name = "postId") Long postId) {
        postApplicationService.deletePost(postId);
        return Result.success();
    }
}
