package com.youyu.basics.interfaces.meta.vo;

import com.youyu.basics.api.meta.MetaType;
import com.youyu.basics.domain.meta.model.MetaConfig;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 平台默认配置列表项（一行 = 一种配置类型）。
 * <p>
 * 未配置的类型也返回（{@code configured=false}），管理端页面才能把白名单里所有类型都列出来；
 * 类型的中文名走 {@code /common/enums?types=metaType}，这里不重复下发。
 */
@Data
public class MetaDefaultVO {

    /** 配置类型（MetaType.value） */
    private Integer metaType;

    /** 配置名称（未配置时为枚举常量名） */
    private String name;

    /** 配置值（JSON 原文）；未配置为 null */
    private String value;

    /** 状态：0-禁用 1-启用；未配置为 null */
    private Integer status;

    /** 是否已配置默认值 */
    private boolean configured;

    /** 更新时间；未配置为 null */
    private LocalDateTime updateTime;

    public static MetaDefaultVO of(MetaType type, MetaConfig meta) {
        MetaDefaultVO vo = new MetaDefaultVO();
        vo.setMetaType(type.getValue());
        vo.setConfigured(meta != null);
        vo.setName(meta == null ? type.name() : meta.name());
        if (meta != null) {
            vo.setValue(meta.value());
            vo.setStatus(meta.status());
            vo.setUpdateTime(meta.updateTime());
        }
        return vo;
    }
}
