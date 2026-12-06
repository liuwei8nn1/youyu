package com.youyu.basics.interfaces.meta.vo;

import com.youyu.basics.domain.meta.model.MetaConfig;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * meta 配置详情（含 JSON 原文，供后台编辑回显）。
 */
@Data
public class MetaDetailVO {

    /** 配置ID */
    private Long id;

    /** 所属领域 */
    private String domain;

    /** 商户ID（0=平台） */
    private Long merchantId;

    /** 配置类型（MetaType.value） */
    private Integer metaType;

    /** 配置名称 */
    private String name;

    /** 配置值（JSON 原文） */
    private String value;

    /** 状态：0-禁用 1-启用 */
    private Integer status;

    /** 更新时间 */
    private LocalDateTime updateTime;

    public static MetaDetailVO of(MetaConfig meta) {
        MetaDetailVO vo = new MetaDetailVO();
        vo.setId(meta.id());
        vo.setDomain(meta.domain());
        vo.setMerchantId(meta.merchantId());
        vo.setMetaType(meta.metaType());
        vo.setName(meta.name());
        vo.setValue(meta.value());
        vo.setStatus(meta.status());
        vo.setUpdateTime(meta.updateTime());
        return vo;
    }
}
