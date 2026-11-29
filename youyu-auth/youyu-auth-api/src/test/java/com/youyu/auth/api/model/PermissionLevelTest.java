package com.youyu.auth.api.model;

import com.youyu.framework.context.UserInfo;
import com.youyu.framework.context.UserType;
import org.junit.Test;

import java.util.Set;

import static org.junit.Assert.*;

/**
 * PermissionLevel 权限判断测试
 */
public class PermissionLevelTest {

    // ==================== UserType 维度 ====================

    /**
     * 测试 NONE 权限 - 所有人都可以访问
     */
    @Test
    public void testNonePermission() {
        assertTrue("NONE 应该允许未登录用户", PermissionLevel.NONE.isAllowed((UserType) null));
        assertTrue("NONE 应该允许 CUSTOMER", PermissionLevel.NONE.isAllowed(UserType.CUSTOMER));
        assertTrue("NONE 应该允许 STAFF", PermissionLevel.NONE.isAllowed(UserType.STAFF));
    }

    /**
     * 测试 LOGIN 权限 - 所有登录用户都可以访问
     */
    @Test
    public void testLoginPermission() {
        assertFalse("LOGIN 不应该允许未登录用户", PermissionLevel.LOGIN.isAllowed((UserType) null));
        assertTrue("LOGIN 应该允许 CUSTOMER", PermissionLevel.LOGIN.isAllowed(UserType.CUSTOMER));
        assertTrue("LOGIN 应该允许 STAFF", PermissionLevel.LOGIN.isAllowed(UserType.STAFF));
    }

    /**
     * 测试 CUSTOMER 权限 - 仅外部顾客可以访问
     */
    @Test
    public void testCustomerPermission() {
        assertFalse("CUSTOMER 不应该允许未登录用户", PermissionLevel.CUSTOMER.isAllowed((UserType) null));
        assertTrue("CUSTOMER 应该允许 CUSTOMER", PermissionLevel.CUSTOMER.isAllowed(UserType.CUSTOMER));
        assertFalse("CUSTOMER 不应该允许 STAFF", PermissionLevel.CUSTOMER.isAllowed(UserType.STAFF));
    }

    /**
     * 测试 STAFF 权限 - 平台员工与商户员工都可以访问
     */
    @Test
    public void testStaffPermission() {
        assertFalse("STAFF 不应该允许未登录用户", PermissionLevel.STAFF.isAllowed((UserType) null));
        assertFalse("STAFF 不应该允许 CUSTOMER", PermissionLevel.STAFF.isAllowed(UserType.CUSTOMER));
        assertTrue("STAFF 应该允许 STAFF", PermissionLevel.STAFF.isAllowed(UserType.STAFF));
    }

    // ==================== UserInfo 维度（商户判定） ====================

    /**
     * 测试 MERCHANT 权限 - 仅商户员工（merchantId 为正整数）可以访问，平台员工（0）不可
     */
    @Test
    public void testMerchantPermission() {
        UserInfo platformStaff = UserInfo.builder()
                .userId(1L).userType(UserType.STAFF.getValue()).merchantId(UserInfo.PLATFORM_MERCHANT_ID).build();
        UserInfo merchantStaff = UserInfo.builder()
                .userId(2L).userType(UserType.STAFF.getValue()).merchantId(10L).build();
        UserInfo customer = UserInfo.builder()
                .userId(3L).userType(UserType.CUSTOMER.getValue()).build();

        assertTrue("MERCHANT 应该允许商户员工", PermissionLevel.MERCHANT.isAllowed(merchantStaff));
        assertFalse("MERCHANT 不应该允许平台员工", PermissionLevel.MERCHANT.isAllowed(platformStaff));
        assertFalse("MERCHANT 不应该允许顾客", PermissionLevel.MERCHANT.isAllowed(customer));
        assertFalse("MERCHANT 不应该允许未登录用户", PermissionLevel.MERCHANT.isAllowed((UserInfo) null));
    }

    /**
     * 测试 STAFF 权限在 UserInfo 维度下依然只判身份类型，不看商户
     */
    @Test
    public void testStaffPermissionWithUserInfo() {
        UserInfo platformStaff = UserInfo.builder()
                .userId(1L).userType(UserType.STAFF.getValue()).merchantId(UserInfo.PLATFORM_MERCHANT_ID).build();
        assertTrue("STAFF 应该允许平台员工", PermissionLevel.STAFF.isAllowed(platformStaff));
    }

    // ==================== 静态方法 ====================

    /**
     * 测试 hasPermission - 满足任一权限级别即可
     */
    @Test
    public void testHasPermissionWithSet() {
        UserInfo staff = UserInfo.builder()
                .userId(1L).userType(UserType.STAFF.getValue()).merchantId(10L).build();
        UserInfo customer = UserInfo.builder()
                .userId(2L).userType(UserType.CUSTOMER.getValue()).build();

        // 场景1: 要求 STAFF 权限，商户员工应该可以通过
        Set<PermissionLevel> staffOnly = Set.of(PermissionLevel.STAFF);
        assertTrue("商户员工应该有 STAFF 权限", PermissionLevel.hasPermission(staffOnly, staff));

        // 场景2: 要求 STAFF 权限，顾客应该不能通过
        assertFalse("顾客不应该有 STAFF 权限", PermissionLevel.hasPermission(staffOnly, customer));

        // 场景3: 要求 MERCHANT 权限，商户员工可以通过，平台员工不可以
        Set<PermissionLevel> merchantOnly = Set.of(PermissionLevel.MERCHANT);
        assertTrue("商户员工应该有 MERCHANT 权限", PermissionLevel.hasPermission(merchantOnly, staff));

        UserInfo platformStaff = UserInfo.builder()
                .userId(3L).userType(UserType.STAFF.getValue()).merchantId(UserInfo.PLATFORM_MERCHANT_ID).build();
        assertFalse("平台员工不应该有 MERCHANT 权限", PermissionLevel.hasPermission(merchantOnly, platformStaff));

        // 场景4: 要求 STAFF 或 MERCHANT，两者都可接受
        Set<PermissionLevel> staffOrMerchant = Set.of(PermissionLevel.STAFF, PermissionLevel.MERCHANT);
        assertTrue("平台员工应该有 STAFF 权限", PermissionLevel.hasPermission(staffOrMerchant, platformStaff));

        // 场景5: 未登录用户只能访问 NONE
        assertFalse("未登录用户不应该有 LOGIN 权限",
                PermissionLevel.hasPermission(Set.of(PermissionLevel.LOGIN), null));
        assertTrue("未登录用户应该有 NONE 权限",
                PermissionLevel.hasPermission(Set.of(PermissionLevel.NONE), null));
    }

    // ==================== fromCode ====================

    /**
     * 测试 fromCode 方法
     */
    @Test
    public void testFromCode() {
        assertEquals("应该解析 NONE", PermissionLevel.NONE, PermissionLevel.fromCode("none"));
        assertEquals("应该解析 LOGIN", PermissionLevel.LOGIN, PermissionLevel.fromCode("login"));
        assertEquals("应该解析 CUSTOMER", PermissionLevel.CUSTOMER, PermissionLevel.fromCode("customer"));
        assertEquals("应该解析 STAFF", PermissionLevel.STAFF, PermissionLevel.fromCode("staff"));
        assertEquals("应该解析 MERCHANT", PermissionLevel.MERCHANT, PermissionLevel.fromCode("merchant"));

        // 大小写不敏感
        assertEquals("应该忽略大小写", PermissionLevel.STAFF, PermissionLevel.fromCode("STAFF"));
        assertEquals("应该忽略大小写", PermissionLevel.MERCHANT, PermissionLevel.fromCode("Merchant"));

        // 无效值返回 NONE
        assertEquals("无效值应该返回 NONE", PermissionLevel.NONE, PermissionLevel.fromCode(null));
        assertEquals("无效值应该返回 NONE", PermissionLevel.NONE, PermissionLevel.fromCode(""));
        assertEquals("无效值应该返回 NONE", PermissionLevel.NONE, PermissionLevel.fromCode("invalid"));
    }

    /**
     * 测试权限级别数值
     */
    @Test
    public void testPermissionLevels() {
        assertEquals("NONE level 应该是 0", 0, PermissionLevel.NONE.getLevel());
        assertEquals("LOGIN level 应该是 1", 1, PermissionLevel.LOGIN.getLevel());
        assertEquals("CUSTOMER level 应该是 2", 2, PermissionLevel.CUSTOMER.getLevel());
        assertEquals("STAFF level 应该是 3", 3, PermissionLevel.STAFF.getLevel());
        assertEquals("MERCHANT level 应该是 4", 4, PermissionLevel.MERCHANT.getLevel());
    }
}
