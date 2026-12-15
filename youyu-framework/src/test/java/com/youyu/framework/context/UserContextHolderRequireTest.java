package com.youyu.framework.context;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.context.UserInfo;
import com.youyu.common.exception.AuthFailException;
import com.youyu.common.i18n.I18N;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link UserContextHolder#requireUserId()} / {@link #requireSid()} 的测试。
 * <p>
 * 守两个点：未登录时抛 {@link AuthFailException}（401）而不是返回 null，也不是业务拒绝（200）；
 * {@code userId} 与 {@code sid} 不混用（资料按 sid 存，订单/地址按 userId 存）。
 */
class UserContextHolderRequireTest {

    /**
     * 纯 POJO 测试没有 Spring 容器：不初始化 I18N 的话，{@code I18N.msg()} 会先抛
     * IllegalStateException，导致「应该抛 BusinessFaultException」的断言看到的是环境错误
     */
    @BeforeEach
    void initI18n() {
        StaticMessageSource source = new StaticMessageSource();
        source.addMessage(BaseI18nKey.NOT_LOGGED_IN, Locale.SIMPLIFIED_CHINESE, "未登录");
        I18N.messageSource = source;
        I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;
    }

    @AfterEach
    void clearContext() {
        UserContextHolder.clear();
        MerchantContextHolder.clear();
        I18N.messageSource = null;
    }

    @Test
    @DisplayName("已登录时 requireUserId 返回上下文的 userId")
    void requireUserIdReturnsContextValue() {
        UserContextHolder.setUserInfo(UserInfo.builder().userId(1001L).sid(77L).build());

        assertEquals(1001L, UserContextHolder.requireUserId());
    }

    @Test
    @DisplayName("已登录时 requireSid 返回上下文的身份ID，且与 userId 是不同值")
    void requireSidReturnsIdentityIdNotUserId() {
        UserContextHolder.setUserInfo(UserInfo.builder().userId(1001L).sid(77L).build());

        assertEquals(77L, UserContextHolder.requireSid());
    }

    @Test
    @DisplayName("未登录（EMPTY）时 requireUserId 抛 AuthFailException（401），不能返回 null")
    void requireUserIdFailsWhenNotLoggedIn() {
        UserContextHolder.clear();

        assertThrows(AuthFailException.class, UserContextHolder::requireUserId);
    }

    @Test
    @DisplayName("未登录时 requireSid 抛 AuthFailException（401）")
    void requireSidFailsWhenNotLoggedIn() {
        UserContextHolder.clear();

        assertThrows(AuthFailException.class, UserContextHolder::requireSid);
    }

    @Test
    @DisplayName("只塞了 userId 没塞 sid 时，requireSid 仍抛异常（禁止拿 userId 顶替身份ID）")
    void requireSidDoesNotFallBackToUserId() {
        UserContextHolder.setUserInfo(UserInfo.builder().userId(1001L).build());

        assertEquals(1001L, UserContextHolder.requireUserId());
        assertThrows(AuthFailException.class, UserContextHolder::requireSid);
    }
}
