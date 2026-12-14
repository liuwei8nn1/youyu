package com.youyu.basics.domain.message.model;

import com.youyu.basics.domain.message.command.MessageCreateCmd;
import com.youyu.basics.domain.message.command.MessageEditAudienceCmd;
import com.youyu.basics.domain.message.command.MessageEditContentCmd;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.I18N;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 消息领域模型单测：只管状态机与必填约束，不碰 Spring / DB。
 */
public class MessageTest {

    /**
     * 纯 POJO 测试没有 Spring 容器：I18N 未初始化时 {@code I18N.msg()} 会先抛
     * IllegalStateException，让「应抛 BusinessFaultException」的断言看到环境错误。这里用真实资源文件兜底。
     */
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

    @Test(expected = BusinessFaultException.class)
    public void draftShouldRejectBlankTitle() {
        Message.draft(cmd("  ", "正文"));
    }

    @Test(expected = BusinessFaultException.class)
    public void draftShouldRejectBlankContent() {
        Message.draft(cmd("标题", " "));
    }

    @Test
    public void draftShouldNormalizePinnedAndTrimText() {
        MessageCreateCmd cmd = new MessageCreateCmd(
                1, 1, " 标题 ", " 正文 ", 2, 1, null, 1, null,
                null, null, null, 9, null);

        Message message = Message.draft(cmd);

        assertTrue(message.isDraft());
        assertEquals("标题", message.getTitle());
        assertEquals("正文", message.getContent());
        assertEquals(Integer.valueOf(0), message.getPinned());
        assertEquals(Integer.valueOf(0), message.getStatus());
    }

    @Test
    public void publishShouldMoveDraftToPublished() {
        Message message = Message.draft(cmd("标题", "正文"));

        message.publish(LocalDateTime.now());

        assertTrue(message.isPublished());
        assertTrue(message.getPublishTime() != null);
    }

    @Test(expected = BusinessFaultException.class)
    public void publishShouldRejectNonDraft() {
        Message message = Message.draft(cmd("标题", "正文"));
        message.publish(LocalDateTime.now());

        message.publish(LocalDateTime.now());
    }

    @Test(expected = BusinessFaultException.class)
    public void withdrawShouldRejectDraft() {
        Message.draft(cmd("标题", "正文")).withdraw(LocalDateTime.now());
    }

    @Test
    public void withdrawShouldMovePublishedToWithdrawn() {
        Message message = Message.draft(cmd("标题", "正文"));
        message.publish(LocalDateTime.now());

        message.withdraw(LocalDateTime.now());

        assertTrue(message.isWithdrawn());
        assertTrue(message.getRevokeTime() != null);
    }

    @Test(expected = BusinessFaultException.class)
    public void withdrawnMessageShouldNotBeEditable() {
        Message message = Message.draft(cmd("标题", "正文"));
        message.publish(LocalDateTime.now());
        message.withdraw(LocalDateTime.now());

        message.editContent(new MessageEditContentCmd(1, "新标题", "新正文", 1, null, null, 0));
    }

    @Test(expected = BusinessFaultException.class)
    public void publishedMessageShouldNotChangeAudience() {
        Message message = Message.draft(cmd("标题", "正文"));
        message.publish(LocalDateTime.now());

        message.editAudience(new MessageEditAudienceCmd(2, List.of("PLATFORM_OPERATOR")));
    }

    private MessageCreateCmd cmd(String title, String content) {
        return new MessageCreateCmd(
                1, 1, title, content, 2, 1, null, 1, null,
                null, null, null, 0, null);
    }
}
