package com.youyu.basics.infrastructure.file.persistence.entity;

import java.io.Serial;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.Bean;
import lombok.Data;

/**
 * 文件持久化对象。
 * <p>
 * 领域行为内聚在领域模型 {@code com.youyu.basics.domain.file.model.File} 中，本类仅承载数据映射。
 * <p>
 * <b>为什么没有继承 {@code BaseDO}</b>：基类把主键固定成 {@code IdType.AUTO}，
 * 而本表主键由应用层的 {@code SnowflakeIdGenerator} 生成（需要走项目统一的
 * Redis workerId 分配，不能用 MyBatis-Plus 自带的 {@code ASSIGN_ID}，否则多实例有重复风险）。
 * 子类无法改写父类字段上的 {@code @TableId}，因此这里完整声明字段。
 * <p>
 * 关于 {@code AUTO} + 手工赋值的边界：单条 insert 的 SQL 里主键列是
 * {@code <if test="id != null">}（{@code insert-ignore-auto-increment-column} 默认 false），
 * 赋了值确实会带上，所以「继承 AUTO 再 set 雪花 ID」单条插入能跑通。但语义仍是「库自增」：
 * 表里 {@code id} 是 {@code BIGINT NOT NULL} 且没有 {@code AUTO_INCREMENT}，漏赋值会直接报错；
 * 一旦打开上面那个全局开关或换用批量注入方法，主键列会被整列排除。故这里显式 {@code INPUT}。
 * 逻辑删除语义与基类一致（{@code delete_time} 时间戳 + {@link TableLogic}）。
 * <p>
 * 不存访问 URL：地址由文件服务实时生成（{@code buildAccessUrl}），域名或存储迁移不影响历史记录。
 */
@Data
@TableName("yy_file")
public class FileDO implements Bean<Long> {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 文件ID（＝主键，雪花算法生成，由应用层赋值） */
    @TableId(type = IdType.INPUT)
    private Long id;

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

    /** 创建时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /** 更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 创建人 */
    private Long createBy;

    /** 更新人 */
    private Long updateBy;

    /** 逻辑删除时间戳（秒），0=未删除 */
    @TableLogic(value = "0", delval = "unix_timestamp()")
    private Long deleteTime;

    // ==================== 字段常量 ====================
    public static final String ID = "id";
    public static final String FILE_SIZE = "file_size";
    public static final String STORAGE_PATH = "storage_path";
    public static final String OWNER_USER_ID = "owner_user_id";
    public static final String MERCHANT_ID = "merchant_id";
    public static final String STATE = "state";
    public static final String EXPIRE_AT = "expire_at";
    public static final String DELETE_TIME = "delete_time";
}
