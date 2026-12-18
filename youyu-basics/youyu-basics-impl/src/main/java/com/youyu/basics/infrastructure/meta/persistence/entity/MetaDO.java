package com.youyu.basics.infrastructure.meta.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 通用配置持久化对象。
 * <p>
 * 继承 {@link LogicDeleteBaseDO}：删除后保留历史行，唯一索引
 * {@code (domain, merchant_id, meta_type, delete_time)} 允许同类型重建。
 * <p>
 * 实现 {@link MerchantScoped}，由租户插件强制追加商户条件；{@code domain} 是共享表的
 * 分区值（每个服务模块只读写自己的 {@code domain}），不是安全边界。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_meta")
public class MetaDO extends LogicDeleteBaseDO implements MerchantScoped {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 所属领域（共享表分区） */
    private String domain;

    /** 商户ID（0=平台） */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long merchantId;

    /** 配置类型（MetaType.value） */
    private Integer metaType;

    /** 配置名称（展示用） */
    private String name;

    /** 配置值（JSON 原文） */
    private String metaValue;

    /** 状态：0-禁用 1-启用 */
    private Integer status;

    // ==================== 字段常量 ====================
    public static final String DOMAIN = "domain";
    public static final String META_TYPE = "meta_type";
    public static final String NAME = "name";
    public static final String META_VALUE = "meta_value";
    public static final String STATUS = "status";
}
