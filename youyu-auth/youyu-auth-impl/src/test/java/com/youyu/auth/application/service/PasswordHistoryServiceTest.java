package com.youyu.auth.application.service;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.youyu.auth.domain.repository.PasswordHistoryRepository;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.util.PasswordUtil;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * {@link PasswordHistoryService} 的复用校验测试
 */
public class PasswordHistoryServiceTest {

    /** 纯 POJO 测试没有 Spring 容器：I18N 未初始化会先抛 IllegalStateException，与业务断言无关 */
    @Before
    public void initI18n() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasenames("base", "messages");
        source.setDefaultEncoding("UTF-8");
        I18N.messageSource = source;
        I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;
    }

    @After
    public void clearI18n() {
        I18N.messageSource = null;
    }

    private static final String CURRENT_RAW = "Current@123";

    private static PasswordHistoryService newService(PasswordHistoryRepository repo, int historySize) {
        try {
            PasswordHistoryService service = new PasswordHistoryService();
            setField(service, "passwordHistoryRepository", repo);
            setField(service, "historySize", historySize);
            return service;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void setField(Object target, String name, Object value) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    @Test
    public void 新密码等于当前密码时拒绝() {
        FakeRepo repo = new FakeRepo();
        PasswordHistoryService service = newService(repo, 5);

        try {
            service.assertNotReused(1L, PasswordUtil.encode(CURRENT_RAW), CURRENT_RAW);
            fail("应当拒绝与当前密码相同的新密码");
        } catch (ClientFaultException e) {
            assertEquals(AuthI18nKey.AUTH_PASSWORD_SAME, e.msgKey());
        }
    }

    @Test
    public void 新密码命中历史时拒绝() {
        FakeRepo repo = new FakeRepo();
        repo.recent.add(PasswordUtil.encode("Old@12345"));
        PasswordHistoryService service = newService(repo, 5);

        try {
            service.assertNotReused(1L, PasswordUtil.encode(CURRENT_RAW), "Old@12345");
            fail("应当拒绝命中历史的新密码");
        } catch (ClientFaultException e) {
            assertEquals(AuthI18nKey.AUTH_PASSWORD_REUSED, e.msgKey());
        }
    }

    @Test
    public void 全新密码通过() {
        FakeRepo repo = new FakeRepo();
        repo.recent.add(PasswordUtil.encode("Old@12345"));
        PasswordHistoryService service = newService(repo, 5);

        service.assertNotReused(1L, PasswordUtil.encode(CURRENT_RAW), "BrandNew@2026");
    }

    @Test
    public void 关闭历史校验时仍挡当前密码() {
        FakeRepo repo = new FakeRepo();
        repo.recent.add(PasswordUtil.encode("Old@12345"));
        PasswordHistoryService service = newService(repo, 0);

        // size=0：历史不参与，旧密码可以复用
        service.assertNotReused(1L, PasswordUtil.encode(CURRENT_RAW), "Old@12345");

        try {
            service.assertNotReused(1L, PasswordUtil.encode(CURRENT_RAW), CURRENT_RAW);
            fail("即便关闭历史校验，也不能与当前密码相同");
        } catch (ClientFaultException e) {
            assertEquals(AuthI18nKey.AUTH_PASSWORD_SAME, e.msgKey());
        }
    }

    @Test
    public void 记录旧密码并裁剪到上限() {
        FakeRepo repo = new FakeRepo();
        PasswordHistoryService service = newService(repo, 5);

        service.recordReplaced(1L, "old-hash");

        assertEquals(1, repo.saved.size());
        assertEquals("old-hash", repo.saved.get(0));
        assertEquals(1, repo.trimCalls);
        assertEquals(5, repo.lastKeep);
    }

    @Test
    public void 关闭历史校验时不记录() {
        FakeRepo repo = new FakeRepo();
        PasswordHistoryService service = newService(repo, 0);

        service.recordReplaced(1L, "old-hash");

        assertEquals(0, repo.saved.size());
        assertEquals(0, repo.trimCalls);
    }

    /**
     * 只实现被测试代码用到的三个方法，避免为了单测引入 Mockito
     */
    private static class FakeRepo implements PasswordHistoryRepository {

        private final List<String> saved = new ArrayList<>();
        private final List<String> recent = new ArrayList<>();
        private int trimCalls;
        private int lastKeep;

        @Override
        public void save(Long identityId, String encodedPassword) {
            saved.add(encodedPassword);
        }

        @Override
        public List<String> findRecent(Long identityId, int limit) {
            return recent.stream().limit(limit).collect(Collectors.toList());
        }

        @Override
        public void deleteBeyond(Long identityId, int keep) {
            trimCalls++;
            lastKeep = keep;
        }
    }
}
