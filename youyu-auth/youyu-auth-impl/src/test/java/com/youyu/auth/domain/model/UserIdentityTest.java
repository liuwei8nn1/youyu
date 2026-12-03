package com.youyu.auth.domain.model;

import org.junit.Test;

import com.youyu.common.context.UserType;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@link UserIdentity} 的强制改密状态机测试
 * <p>
 * 这段状态直接影响网关是否放行请求，错一处就会出现「改完密码还被拦」
 * 或「初始密码一直能用」两种事故。
 */
public class UserIdentityTest {

    private static final String PASSWORD = "Init@12345";

    @Test
    public void 自助注册不需要强制改密() {
        UserIdentity identity = UserIdentity.create(null, "customer01",
                UserIdentity.encryptPassword(PASSWORD), UserType.CUSTOMER);

        assertFalse(identity.isMustChangePassword());
    }

    @Test
    public void 管理员创建后置为强制改密() {
        UserIdentity identity = UserIdentity.create(1L, "staff01",
                UserIdentity.encryptPassword(PASSWORD), UserType.STAFF);

        identity.markMustChangePassword();

        assertTrue(identity.isMustChangePassword());
    }

    @Test
    public void 本人改密后清除强制改密标记() {
        UserIdentity identity = UserIdentity.create(1L, "staff01",
                UserIdentity.encryptPassword(PASSWORD), UserType.STAFF);
        identity.markMustChangePassword();

        identity.changePasswordWithVerification(PASSWORD, "NewPass@123");

        assertFalse(identity.isMustChangePassword());
        assertTrue(identity.verifyPassword("NewPass@123", identity.getPassword()));
    }

    @Test
    public void 管理员重置密码会重新置为强制改密() {
        UserIdentity identity = UserIdentity.create(1L, "staff01",
                UserIdentity.encryptPassword(PASSWORD), UserType.STAFF);
        identity.changePasswordWithVerification(PASSWORD, "NewPass@123");
        assertFalse(identity.isMustChangePassword());

        identity.resetPasswordByAdmin(UserIdentity.encryptPassword("Reset@12345"));

        assertTrue(identity.isMustChangePassword());
        assertTrue(identity.verifyPassword("Reset@12345", identity.getPassword()));
    }

    @Test
    public void 从数据库恢复时保留强制改密标记() {
        UserIdentity identity = UserIdentity.restore(9L, 1L, "staff01", "encoded",
                UserType.STAFF.getValue(), 0L, true, true, null, null);

        assertTrue(identity.isMustChangePassword());
        assertEquals("staff01", identity.getUsername());
    }

    @Test
    public void 恢复时标记为null按不需要改密处理() {
        UserIdentity identity = UserIdentity.restore(9L, 1L, "staff01", "encoded",
                UserType.STAFF.getValue(), 1L, true, null, null, null);

        assertFalse(identity.isMustChangePassword());
    }
}
