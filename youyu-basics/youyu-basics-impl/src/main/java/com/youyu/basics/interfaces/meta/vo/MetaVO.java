package com.youyu.basics.interfaces.meta.vo;

import com.youyu.basics.domain.meta.model.MetaConfig;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * meta 配置列表项。
 * <p>
 * 列表不返回配置值：值最大 64KB，分页列出来会让响应体成倍膨胀，
 * 需要看值请走详情接口。
 */
@Data
public class MetaVO {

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

    /** 状态：0-禁用 1-启用 */
    private Integer status;

    /** 更新时间 */
    private LocalDateTime updateTime;

    public static MetaVO of(MetaConfig meta) {
        MetaVO vo = new MetaVO();
        vo.setId(meta.id());
        vo.setDomain(meta.domain());
        vo.setMerchantId(meta.merchantId());
        vo.setMetaType(meta.metaType());
        vo.setName(meta.name());
        vo.setStatus(meta.status());
        vo.setUpdateTime(meta.updateTime());
        return vo;
    }
}
