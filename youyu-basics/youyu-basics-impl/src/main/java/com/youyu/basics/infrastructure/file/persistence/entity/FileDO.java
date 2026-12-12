package com.youyu.basics.infrastructure.file.persistence.entity;

import java.io.Serial;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 文件持久化对象。
 * <p>
 * 领域行为内聚在领域模型 {@code com.youyu.basics.domain.file.model.File} 中，本类仅承载数据映射。
 * <p>
 * <b>主键</b>：继承 {@link LogicDeleteBaseDO}，策略来自 {@code BaseDO} 的
 * {@code @TableId(type = IdType.AUTO)}，但本表用的是应用层生成的雪花 ID（走项目统一的
 * Redis workerId 分配，不能用 MyBatis-Plus 的 {@code ASSIGN_ID}，多实例会撞）。
 * 约定是：<b>插入前必须赋值</b>。
 * <p>
 * {@code AUTO} 下 id 非空时主键列会进 INSERT（{@code <if test="id != null">}），赋值即生效，
 * MP 也不会自己补值（{@code AUTO} 不在 {@code populateKeys} 的生成范围）。
 * 漏赋值时主键列被省略，而 {@code yy_file.id} 是 {@code BIGINT NOT NULL} 且没有
 * {@code AUTO_INCREMENT}，会直接报错，不会静默写成库自增值。
 * <p>
 * 不存访问 URL：地址由文件服务实时生成（{@code buildAccessUrl}），域名或存储迁移不影响历史记录。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_file")
public class FileDO extends LogicDeleteBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 文件名称 */
    private String fileName;

    /** 文件大小（字节） */
    private Long fileSize;

    /** 文件类型（MIME） */
    private String contentType;

    /** 存储相对路径 */
    private String storagePath;

    /** 归属用户（上传者） */
    private Long ownerUserId;

    /** 商户ID（可空） */
    private Long merchantId;

    /** 业务类型（avatar / product / export ...） */
    private String businessType;

    /** 存储类型（local / s3 ...） */
    private String storeType;

    /** 状态：PENDING-待确认 / PUBLISHED-已发布 */
    private String state;

    /** PENDING 过期时间戳（秒）；PUBLISHED 后为空 */
    private Long expireAt;

    // ==================== 字段常量 ====================
    // id / create_time / update_time 继承自 BaseDO，delete_time 继承自 LogicDeleteBaseDO
    public static final String FILE_SIZE = "file_size";
    public static final String STORAGE_PATH = "storage_path";
    public static final String OWNER_USER_ID = "owner_user_id";
    public static final String MERCHANT_ID = "merchant_id";
    public static final String STATE = "state";
    public static final String EXPIRE_AT = "expire_at";
}
