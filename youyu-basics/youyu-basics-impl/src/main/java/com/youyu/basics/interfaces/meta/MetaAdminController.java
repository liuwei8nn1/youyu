package com.youyu.basics.interfaces.meta;

import com.youyu.auth.api.model.Permission;
import com.youyu.basics.api.meta.MetaType;
import com.youyu.basics.application.meta.dto.MetaCreateRequest;
import com.youyu.basics.application.meta.dto.MetaDefaultSaveRequest;
import com.youyu.basics.application.meta.dto.MetaIdRequest;
import com.youyu.basics.application.meta.dto.MetaPageRequest;
import com.youyu.basics.application.meta.dto.MetaUpdateRequest;
import com.youyu.basics.application.meta.service.MetaApplicationService;
import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.domain.meta.model.MetaConfig;
import com.youyu.basics.interfaces.meta.vo.MetaDefaultVO;
import com.youyu.basics.interfaces.meta.vo.MetaDetailVO;
import com.youyu.basics.interfaces.meta.vo.MetaVO;
import com.youyu.common.context.UserType;
import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.context.MerchantContextHolder;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * meta 配置管理接口（管理端）。
 * <p>
 * 权限码 {@code meta:view / create / update / delete}。
 * 这一组是「本商户」那一层：商户员工读写本商户那份，平台员工读写平台自营（{@code 0}）那份，
 * 商户边界由租户插件在 SQL 层强制追加，<b>不接受请求体指定商户</b>。
 * 「按商户看别人的配置」属于另一套入口（走 {@code runAsMerchant}），不在这里。
 * <p>
 * 配置类型集合由 {@code MetaType} 白名单封闭：后台只能改名称 / 值 / 状态，不能新增类型。
 * <p>
 * <b>平台默认层</b>（{@code /meta/default/**}）是另一组权限码 {@code meta:default:view / update}：
 * 改一次默认值等于改掉所有没自配的商户，与改本商户配置不该是同一个授权。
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

    // ==================== 平台默认层（merchant_id = -1） ====================

    /** 平台默认配置列表（每种类型一行，未配置也返回） */
    @Operation(summary = "平台默认配置列表")
    @GetMapping("/default/list")
    @Permission(value = "meta:default:view", userType = UserType.STAFF)
    public Result<List<MetaDefaultVO>> defaultList() {
        requirePlatformStaff();
        List<MetaDefaultVO> list = CollectionUtil.toList(List.of(MetaType.CACHE),
                type -> MetaDefaultVO.of(type, metaApplicationService.findDefault(type)));
        return Result.success(list);
    }

    /** 保存平台默认配置（按类型 upsert） */
    @Operation(summary = "保存平台默认配置")
    @PostMapping("/default/save")
    @Permission(value = "meta:default:update", userType = UserType.STAFF)
    public Result<Void> defaultSave(@RequestBody MetaDefaultSaveRequest request) {
        requirePlatformStaff();
        metaApplicationService.saveDefault(request.getMetaType(), request.getName(),
                request.getValue(), request.getStatus());
        return Result.success();
    }

    /**
     * 默认层只能由平台员工维护。
     * <p>
     * 权限码之外再加一道：{@code meta:default:update} 这种按钮在「角色分配」里理论上可能被授给商户角色，
     * 而默认值是全平台兜底，越权改一次就影响所有商户。
     */
    private void requirePlatformStaff() {
        if (!MerchantContextHolder.isPlatformMerchant()) {
            throw new DomainException(I18N.msg(BasicsI18nKey.META_DEFAULT_PLATFORM_ONLY));
        }
    }
}
