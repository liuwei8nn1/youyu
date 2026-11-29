package com.youyu.auth.sdk;

import java.util.List;
import java.util.Set;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserInfo;
import com.youyu.framework.context.UserType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link AuthServiceClient} 权限码判定测试
 * <p>
 * 重点守住<b>权限码大小写不对称</b>这个坑。
 * <p>
 * 原来的实现把入参 {@code toUpperCase()} 后拿去做内置码的 switch 匹配，
 * 但业务码分支却用<b>原始入参</b>去 {@code contains} 缓存集合；
 * 而集合来自 DB（{@code yy_sys_menu.permission_code}），那里是小写冒号风格。
 * 于是 {@code @Permission("Role:Create")} 会被拿去和 {@code ["role:create"]} 比 ——
 * 永远不中，静默判否。表现是<b>「明明授权了却 403」</b>，且没有任何日志线索。
 * 现在两侧统一归一为小写，写法随意。
 * <p>
 * 纯 POJO 测试：{@code AuthServiceClient} 是普通类，直接 new 即可，不需要 Spring 容器。
 */
class AuthServiceClientPermissionCodeTest {

    /**
     * 回源桩：模拟 auth-service 返回 DB 里的原始权限码（小写）
     */
    private static AuthServiceClient clientWithPermissions(final String... codes) {
        final List<String> dbCodes = List.of(codes);
        AuthFeignClient stub = (userId, userType) -> Result.success(dbCodes);
        return new AuthServiceClient(stub);
    }

    private static UserInfo staff() {
        return UserInfo.builder().userId(1L).sid(1L).userType(UserType.STAFF.getValue())
                .merchantId(UserInfo.PLATFORM_MERCHANT_ID).build();
    }

    private static UserInfo merchantStaff() {
        return UserInfo.builder().userId(2L).sid(2L).userType(UserType.STAFF.getValue())
                .merchantId(10L).build();
    }

    private static UserInfo customer() {
        return UserInfo.builder().userId(3L).sid(3L).userType(UserType.CUSTOMER.getValue()).build();
    }

    @Nested
    @DisplayName("业务权限码大小写不敏感")
    class BusinessCodeCaseInsensitivity {

        @Test
        @DisplayName("注解写大写 / 混合大小写都能命中 DB 里的��写权限码")
        void uppercaseAndMixedCaseShouldMatch() {
            AuthServiceClient client = clientWithPermissions("role:create", "user:view");

            assertTrue(client.hasPermission(staff(), "role:create"), "原样小写");
            assertTrue(client.hasPermission(staff(), "Role:Create"), "首字母大写");
            assertTrue(client.hasPermission(staff(), "ROLE:CREATE"), "全大写");
            assertTrue(client.hasPermission(staff(), "rOlE:CrEaTe"), "混合大小写");
        }

        @Test
        @DisplayName("getUserPermissions 返回的集合已归一为小写")
        void permissionSetIsLowercased() {
            // 模拟有人手工往 DB 里写了非小写权限码
            AuthServiceClient client = clientWithPermissions("Role:Create", "USER:VIEW");

            Set<String> permissions = client.getUserPermissions(1L, UserType.STAFF.getValue());

            assertEquals(Set.of("role:create", "user:view"), permissions,
                    "集合侧必须归一为小写，否则和查询侧对不上");
        }

        @Test
        @DisplayName("DB 里写成大写也能被小写查询命中（归一方向选了 DB 侧的宽容）")
        void dbSideUppercaseStillMatches() {
            AuthServiceClient client = clientWithPermissions("ROLE:CREATE");

            assertTrue(client.hasPermission(staff(), "role:create"),
                    "两侧都归一，所以 DB 侧写成大写也照样命中");
        }

        @Test
        @DisplayName("入参前后空白被忽略")
        void surroundingWhitespaceIgnored() {
            AuthServiceClient client = clientWithPermissions("role:create");

            assertTrue(client.hasPermission(staff(), "  role:create  "));
        }

        @Test
        @DisplayName("未授权的权限码仍然判否（归一不能放宽权限）")
        void ungrantedCodeStillDenied() {
            AuthServiceClient client = clientWithPermissions("role:view");

            assertFalse(client.hasPermission(staff(), "role:create"),
                    "归一只解决大小写，不应让未授权的码通过");
        }
    }

    @Nested
    @DisplayName("hasAnyPermission / hasAllPermissions 同样大小写不敏感")
    class AnyAndAll {

        @Test
        void hasAnyPermissionIgnoresCase() {
            AuthServiceClient client = clientWithPermissions("role:create", "user:view");

            assertTrue(client.hasAnyPermission(1L, UserType.STAFF.getValue(), "ROLE:DELETE", "User:View"));
            assertFalse(client.hasAnyPermission(1L, UserType.STAFF.getValue(), "role:delete"));
        }

        @Test
        void hasAllPermissionsIgnoresCase() {
            AuthServiceClient client = clientWithPermissions("role:create", "user:view");

            assertTrue(client.hasAllPermissions(1L, UserType.STAFF.getValue(), "Role:Create", "USER:VIEW"));
            assertFalse(client.hasAllPermissions(1L, UserType.STAFF.getValue(), "Role:Create", "user:delete"));
        }

        @Test
        void nullCodeInVarargsIsHandledNotNpe() {
            AuthServiceClient client = clientWithPermissions("role:create");

            // null 不算「已授权」，也不能 NPE
            assertFalse(client.hasAllPermissions(1L, UserType.STAFF.getValue(), (String) null));
            assertFalse(client.hasAnyPermission(1L, UserType.STAFF.getValue(), (String) null));
        }
    }

    @Nested
    @DisplayName("内置权限码行为不变")
    class BuiltInCodes {

        @Test
        @DisplayName("内置码大小写不敏感")
        void builtInCodesIgnoreCase() {
            AuthServiceClient client = clientWithPermissions();

            assertTrue(client.hasPermission(staff(), "staff"));
            assertTrue(client.hasPermission(staff(), Permission.STAFF));
            assertTrue(client.hasPermission(customer(), "customer"));
            assertTrue(client.hasPermission(staff(), Permission.NONE));
        }

        @Test
        @DisplayName("MERCHANT 只放行 merchantId 为正整数的员工，平台员工判否")
        void merchantRequiresNonNullMerchantId() {
            AuthServiceClient client = clientWithPermissions();

            assertTrue(client.hasPermission(merchantStaff(), Permission.MERCHANT), "商户员工应放行");
            assertFalse(client.hasPermission(staff(), Permission.MERCHANT), "平台员工（merchantId 为 0）应判否");
        }

        @Test
        @DisplayName("内置码不回源（桩被调用 0 次）")
        void builtInCodesDoNotCallRemote() {
            final int[] calls = {0};
            AuthFeignClient counting = (userId, userType) -> {
                calls[0]++;
                return Result.success(List.of());
            };
            AuthServiceClient client = new AuthServiceClient(counting);

            client.hasPermission(staff(), Permission.STAFF);
            client.hasPermission(staff(), Permission.MERCHANT);
            client.hasPermission(customer(), Permission.LOGIN);

            assertEquals(0, calls[0], "内置码是纯本地判断，不该产生任何远程调用");
        }
    }

    @Nested
    @DisplayName("fail closed")
    class FailClosed {

        @Test
        @DisplayName("回源失败视为无权限，而不是放行")
        void remoteFailureDenies() {
            AuthFeignClient failing = (userId, userType) -> {
                throw new IllegalStateException("auth-service 不可用");
            };
            AuthServiceClient client = new AuthServiceClient(failing);

            assertFalse(client.hasPermission(staff(), "role:create"),
                    "查不到权限必须判否，不能放行");
        }

        @Test
        @DisplayName("空 data 视为无权限")
        void emptyDataDenies() {
            AuthFeignClient empty = (userId, userType) -> Result.success(null);
            AuthServiceClient client = new AuthServiceClient(empty);

            assertFalse(client.hasPermission(staff(), "role:create"));
        }

        @Test
        @DisplayName("未登录 / 参数为空一律判否")
        void nullArgsDenied() {
            AuthServiceClient client = clientWithPermissions("role:create");

            assertFalse(client.hasPermission(null, "role:create"));
            assertFalse(client.hasPermission(UserInfo.EMPTY, "role:create"));
            assertFalse(client.hasPermission(staff(), null));
        }
    }
}
