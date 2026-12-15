package com.youyu.user.application.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.framework.cache.sync.core.CacheCleanHandler;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.user.application.converter.DeptRequestConverter;
import com.youyu.user.application.dto.CreateDeptRequest;
import com.youyu.user.application.dto.UpdateDeptRequest;
import com.youyu.user.api.constant.UserI18nKey;
import com.youyu.user.domain.command.CreateDeptCmd;
import com.youyu.user.domain.command.UpdateDeptCmd;
import com.youyu.user.domain.model.Dept;
import com.youyu.user.domain.repository.DeptRepository;
import com.youyu.user.domain.repository.EmployeeRepository;
import com.youyu.user.interfaces.converter.DeptConverter;
import com.youyu.user.interfaces.vo.DeptVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;

/**
 * 部门应用服务
 * <p>
 * 全量部门列表走 JVM 本地缓存，写操作后通过 Redis MQ 广播清理各实例缓存。
 * <p>
 * <b>缓存 key 是 merchantId</b>：{@code listAll()} 返回的是「当前身份可见的全部部门」，
 * 商户员工只看到本商户，平台员工看到全量 —— 同一份缓存不能跨身份复用。
 * 平台用 {@code 0} 占位（{@link UserContextHolder#getMerchantId()} 返回 0 表示平台；返回 null 仅出现在顾客上下文）。
 */
@Slf4j
@Service
public class DeptApplicationService implements CacheCleanHandler {

    /** 本地缓存：key=merchantId（0 表示平台），value=该视角下的全部部门 */
    private static final Cache<Long, List<Dept>> CACHE = Caffeine.newBuilder()
            .initialCapacity(8)
            .maximumSize(1024)
            .expireAfterAccess(1, TimeUnit.HOURS)
            .build();

    private static final String CACHE_TYPE = "user";
    private static final String CACHE_SUB_TYPE = "dept";

    private final DeptRepository deptRepository;
    private final EmployeeRepository employeeRepository;
    private final ObjectProvider<CacheSyncPublisher> cacheSyncPublisherProvider;
    private final OperLogPublisher operLogPublisher;

    public DeptApplicationService(DeptRepository deptRepository,
                                  EmployeeRepository employeeRepository,
                                  ObjectProvider<CacheSyncPublisher> cacheSyncPublisherProvider,
                                  OperLogPublisher operLogPublisher) {
        this.deptRepository = deptRepository;
        this.employeeRepository = employeeRepository;
        this.cacheSyncPublisherProvider = cacheSyncPublisherProvider;
        this.operLogPublisher = operLogPublisher;
    }

    /**
     * 创建部门
     */
    @Transactional
    public Long createDept(CreateDeptRequest request) {
        CreateDeptCmd cmd = DeptRequestConverter.INSTANCE.toCreateCmd(request);
        // 检查父部门是否存在（parentId=0表示根部门，不需要检查）
        if (cmd.parentId() != null && cmd.parentId() != 0) {
            deptRepository.findById(cmd.parentId())
                    .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.DEPARTMENT_PARENT_NOT_FOUND, cmd.parentId()));
        }

        // 检查部门编码唯一性（编码必填，同商户内唯一；库上还有 uk_merchant_dept_code_delete_time 兜底）
        if (deptRepository.existsByDeptCode(cmd.deptCode())) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.DEPT_CODE_EXISTS,  cmd.deptCode());
        }

        // 商户归属由当前登录者决定：商户员工的部门树在本商户内自成体系
        Dept dept = Dept.create(UserContextHolder.getMerchantId(), cmd);

        Long deptId = deptRepository.save(dept);
        evictDeptCache(dept.getMerchantId());
        publishAudit("创建部门", Map.of("deptId", deptId,
                "deptName", cmd.deptName() == null ? "" : cmd.deptName()));
        return deptId;
    }

    /**
     * 更新部门
     */
    @Transactional
    public void updateDept(UpdateDeptRequest request) {
        UpdateDeptCmd cmd = DeptRequestConverter.INSTANCE.toUpdateCmd(request);
        Dept dept = deptRepository.findById(cmd.deptId())
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.DEPARTMENT_NOT_FOUND, cmd.deptId()));

        // 改编码时也要查重，否则会直接撞库上的唯一索引
        if (cmd.deptCode() != null && !cmd.deptCode().isBlank()
                && !cmd.deptCode().equals(dept.getDeptCode())
                && deptRepository.existsByDeptCode(cmd.deptCode())) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.DEPT_CODE_EXISTS,  cmd.deptCode());
        }

        dept.updateInfo(cmd);
        deptRepository.update(dept);
        evictDeptCache(dept.getMerchantId());
        publishAudit("更新部门", Map.of("deptId", cmd.deptId(),
                "deptName", cmd.deptName() == null ? "" : cmd.deptName()));
    }

    /**
     * 删除部门
     */
    @Transactional
    public void deleteDept(Long deptId) {
        Dept dept = deptRepository.findById(deptId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.DEPARTMENT_NOT_FOUND, deptId));

        // 检查是否有子部门
        if (deptRepository.hasChildren(deptId)) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, UserI18nKey.DEPT_HAS_CHILDREN);
        }

        // 检查是否还有员工挂在该部门下，否则会留下 dept_id 指向空部门的孤儿档案
        if (employeeRepository.existsByDeptId(deptId)) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, UserI18nKey.DEPT_HAS_EMPLOYEES);
        }

        deptRepository.removeById(deptId);
        evictDeptCache(dept.getMerchantId());
        publishAudit("删除部门", Map.of("deptId", deptId,
                "deptName", dept.getDeptName() == null ? "" : dept.getDeptName()));
    }

    /**
     * 获取所有部门（树形结构）
     */
    public List<DeptVO> getDeptTree() {
        return buildDeptVOTree(listAllCached(), 0L);
    }

    /**
     * 获取所有部门（平铺列表）
     */
    public List<DeptVO> getAllDepts() {
        return DeptConverter.INSTANCE.toVOList(listAllCached());
    }

    /**
     * 按当前身份读穿缓存：商户员工只缓存本商户视角，平台缓存全量视角（0）。
     */
    private List<Dept> listAllCached() {
        long scope = scopeOf(UserContextHolder.getMerchantId());
        return CACHE.get(scope, key -> deptRepository.listAll());
    }

    /**
     * 广播清理部门缓存。
     * <p>
     * 平台视角（0）包含所有商户的部门，所以任何商户的变更都必须同时清平台缓存。
     */
    private void evictDeptCache(Long merchantId) {
        long scope = scopeOf(merchantId);
        CacheSyncPublisher publisher = cacheSyncPublisherProvider.getIfAvailable();
        if (publisher == null) {
            // 未启用缓存同步（如未配置 cache.sync.enabled）：只能清本机，其他实例靠 TTL 兜底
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
        log.debug("部门缓存已清理: merchantId={}", cacheKey);
    }

    private List<DeptVO> buildDeptVOTree(List<Dept> allDepts, Long parentId) {
        if (CollectionUtils.isEmpty(allDepts)) {
            return Collections.emptyList();
        }
        return allDepts.stream()
                .filter(dept -> dept.getParentId().equals(parentId))
                .map(dept -> {
                    DeptVO vo = DeptConverter.INSTANCE.toVO(dept);
                    vo.setChildren(buildDeptVOTree(allDepts, dept.getId()));
                    return vo;
                })
                .collect(Collectors.toList());
    }
}
