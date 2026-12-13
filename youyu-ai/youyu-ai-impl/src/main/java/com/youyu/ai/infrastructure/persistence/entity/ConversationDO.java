package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * AI 会话持久化对象。
 * <p>
 * 删除走 status=0 的业务删除（保留账本关联），不是物理删除，所以用 {@link BaseDO} 自己维护 status 字段。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_ai_conversation")
public class ConversationDO extends BaseDO {

    public static final String TABLE = "yy_ai_conversation";

    @Serial
    private static final long serialVersionUID = 1L;

    private Long userId;
    private String title;
    private Integer status;
    private Integer turnCount;
    private String summary;
    private LocalDateTime lastMessageAt;
}
