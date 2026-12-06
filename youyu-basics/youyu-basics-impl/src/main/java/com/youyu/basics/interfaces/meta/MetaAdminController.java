package com.youyu.basics.interfaces.meta;

import com.youyu.auth.api.model.Permission;
import com.youyu.basics.application.meta.dto.MetaCreateRequest;
import com.youyu.basics.application.meta.dto.MetaIdRequest;
import com.youyu.basics.application.meta.dto.MetaPageRequest;
import com.youyu.basics.application.meta.dto.MetaUpdateRequest;
import com.youyu.basics.application.meta.service.MetaApplicationService;
import com.youyu.basics.domain.meta.model.MetaConfig;
import com.youyu.basics.interfaces.meta.vo.MetaDetailVO;
import com.youyu.basics.interfaces.meta.vo.MetaVO;
import com.youyu.common.context.UserType;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * meta 配置管理接口（管理端）。
 * <p>
 * 权限码 {@code meta:view / create / update / delete}。
 * 平台员工看全平台、可按商户筛选；商户员工只能看 / 改本商户
 * （商户边界由仓储层的 {@code MerchantScopedRepositoryImpl} 强制追加）。
 * <p>
 * 配置类型集合由 {@code MetaType} 白名单封闭：后台只能改名称 / 值 / 状态，不能新增类型。
 */
@Tag(name = "通用配置", description = "meta 配置管理（管理端）")
@RestController
@RequestMapping("/meta")
public class MetaAdminController {

    @Resource
    private MetaApplicationService metaApplicationService;

    /** 分页查询 */
    @Operation(summary = "meta 配置分页查询")
    @PostMapping("/page")
    @Permission(value = "meta:view", userType = UserType.STAFF)
    public Result<Page<MetaVO>> page(ProxyRequest q, @RequestBody MetaPageRequest request) {
        Page<MetaConfig> page = metaApplicationService.page(q.getPage(), request);
        return Result.success(page.transform(MetaVO::of));
    }

    /** 详情（含配置值，供编辑回显） */
    @Operation(summary = "meta 配置详情")
    @PostMapping("/detail")
    @Permission(value = "meta:view", userType = UserType.STAFF)
    public Result<MetaDetailVO> detail(@RequestBody MetaIdRequest request) {
        return Result.success(MetaDetailVO.of(metaApplicationService.detail(request.getId())));
    }

    /** 新建配置 */
    @Operation(summary = "新建 meta 配置")
    @PostMapping("/create")
    @Permission(value = "meta:create", userType = UserType.STAFF)
    public Result<Void> create(@RequestBody MetaCreateRequest request) {
        metaApplicationService.create(request);
        return Result.success();
    }

    /** 修改配置（类型不可改） */
    @Operation(summary = "修改 meta 配置（类型不可改）")
    @PostMapping("/update")
    @Permission(value = "meta:update", userType = UserType.STAFF)
    public Result<Void> update(@RequestBody MetaUpdateRequest request) {
        metaApplicationService.update(request);
        return Result.success();
    }

    /** 删除配置（逻辑删除） */
    @Operation(summary = "删除 meta 配置")
    @PostMapping("/delete")
    @Permission(value = "meta:delete", userType = UserType.STAFF)
    public Result<Void> delete(@RequestBody MetaIdRequest request) {
        metaApplicationService.delete(request.getId());
        return Result.success();
    }
}
