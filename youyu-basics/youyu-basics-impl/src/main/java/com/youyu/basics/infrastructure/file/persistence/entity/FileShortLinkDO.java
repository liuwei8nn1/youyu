package com.youyu.basics.infrastructure.file.persistence.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 文件短链持久化对象。
 * <p>
 * 主键自增（短码是随机的，不需要雪花），逻辑删除语义沿用基类（{@code delete_time} 时间戳）。
 * <p>
 * 不存跳转目标地址：目标由文件服务实时生成（{@code buildAccessUrl}），
 * 域名变更/存储迁移不影响已发出的短链。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_file_short_link")
public class FileShortLinkDO extends LogicDeleteBaseDO {

    /** 短码（随机 Base62） */
    private String code;

    /** 关联文件ID */
    private Long fileId;

    /** 创建者（撤销鉴权用） */
    private Long ownerUserId;

    /** 失效时间戳（秒）；NULL = 永久 */
    private Long expireAt;

    /** 累计跳转次数 */
    private Long accessCount;

    /** 最后跳转时间 */
    private LocalDateTime lastAccessTime;

    /** 备注 */
    private String remark;

    // ==================== 字段常量 ====================
    public static final String CODE = "code";
    public static final String FILE_ID = "file_id";
    public static final String OWNER_USER_ID = "owner_user_id";
    public static final String EXPIRE_AT = "expire_at";
    public static final String ACCESS_COUNT = "access_count";
    public static final String LAST_ACCESS_TIME = "last_access_time";
    public static final String DELETE_TIME = "delete_time";
}
