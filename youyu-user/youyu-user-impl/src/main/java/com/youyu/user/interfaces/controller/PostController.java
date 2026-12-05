package com.youyu.user.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.framework.datasource.mybatis.Page;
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
@Tag(name = "岗位管理", description = "岗位管理")
@RestController
@RequestMapping("/post")
public class PostController {

    @Resource
    private PostApplicationService postApplicationService;
    @Operation(summary = "分页查询岗位")
    @GetMapping("/list")
    @Permission(value = "post:view", userType = UserType.STAFF)
    public Result<Page<PostVO>> listPosts(ProxyRequest q, PostQueryRequest query) {
        Page<?> page = q.getPage();
        return Result.success(postApplicationService.listPosts(page, query));
    }

    @Operation(summary = "全量岗位列表")
    @GetMapping("/all")
    @Permission(value = "post:view", userType = UserType.STAFF)
    public Result<List<PostVO>> listAllPosts() {
        return Result.success(postApplicationService.listAllPosts());
    }

    @Operation(summary = "岗位详情")
    @GetMapping("detail")
    @Permission(value = "post:view", userType = UserType.STAFF)
    public Result<PostVO> getPost(@RequestParam("id") Long id) {
        return Result.success(postApplicationService.getPost(id));
    }

    @Operation(summary = "创建岗位")
    @PostMapping("/create")
    @Permission(value = "post:create", userType = UserType.STAFF)
    public Result<Long> createPost(@Valid @RequestBody CreatePostRequest request) {
        return Result.success(postApplicationService.createPost(request));
    }

    @Operation(summary = "更新岗位")
    @PostMapping("/update")
    @Permission(value = "post:update", userType = UserType.STAFF)
    public Result<Void> updatePost(@Valid @RequestBody UpdatePostRequest request) {
        postApplicationService.updatePost(request);
        return Result.success();
    }

    @Operation(summary = "删除岗位")
    @PostMapping("/delete")
    @Permission(value = "post:delete", userType = UserType.STAFF)
    public Result<Void> deletePost(@RequestParam(name = "postId") Long postId) {
        postApplicationService.deletePost(postId);
        return Result.success();
    }
}
