package com.youyu.basics.api.meta;

import com.youyu.basics.api.constant.BasicsI18nKey;

import com.youyu.common.enums.LabelI18nProxy;
import com.youyu.common.enums.ValueProxy;
import lombok.Getter;

/**
 * meta 配置所属领域。
 * <p>
 * basics 是多领域服务，用本枚举列出 {@code yy_meta.domain} 可用的分区值；
 * {@link MetaType} 通过 {@code MetaDomain.BASICS.getValue()} 引用，字段类型仍是 String。
 * <p>
 * 单领域服务不需要本枚举，直接在 {@link MetaType} 构造器里写死自己的 domain 字符串即可。
 */
@Getter
public enum MetaDomain implements LabelI18nProxy<MetaDomain, String> {

    /** 基础 / 系统级配置 */
    BASICS("basics", BasicsI18nKey.META_DOMAIN_BASICS),
    /** AI 服务配置 */
    AI("ai", BasicsI18nKey.META_DOMAIN_AI);

    /** 枚举常量缓存（避免每次 values() 拷贝） */
    public static final MetaDomain[] CACHE = values();

    private final String value;
    private final ValueProxy<MetaDomain, String> proxy;

    MetaDomain(String value, String labelCode) {
        this.value = value;
        this.proxy = new ValueProxy<>(this, value, labelCode);
    }

    /**
     * 按 value 查找领域。
     *
     * @param value 数据库 / 接口中的 {@code domain}
     * @return 匹配的领域；不存在时为 {@code null}
     */
    public static MetaDomain of(String value) {
        if (value == null) {
            return null;
        }
        for (MetaDomain domain : CACHE) {
            if (domain.value.equals(value)) {
                return domain;
            }
        }
        return null;
    }
}
