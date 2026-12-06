package com.youyu.basics.api.meta;

/**
 * meta 模块国际化 key（api 侧）。
 * <p>
 * 放在 api 而不是 impl 的 {@code BasicsI18nKey}：{@link MetaType} / {@link MetaDomain}
 * 的 labelCode 在 api 里声明，api 不能反向依赖 impl。
 * <p>
 * 这里放 api 侧需要的 key：枚举 label + 值对象校验文案（值类在 api，引用不到 impl 的常量）；
 * 服务层错误文案仍在 impl 的 {@code BasicsI18nKey}。
 * 两份文案（messages.properties / messages_zh_CN.properties）都要补。
 */
public final class MetaI18nKey {

    /** 领域：基础服务 */
    public static final String DOMAIN_BASICS = "meta.domain.basics";

    /** 类型：客服联系方式 */
    public static final String TYPE_CUSTOMER_SERVICE = "meta.type.customer.service";

    /** 客服联系方式至少填写一项 */
    public static final String TYPE_CUSTOMER_SERVICE_CONTACT_REQUIRED = "meta.type.customer.service.contact.required";

    private MetaI18nKey() {
    }
}
