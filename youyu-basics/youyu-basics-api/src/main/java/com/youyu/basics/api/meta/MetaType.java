package com.youyu.basics.api.meta;

import com.youyu.basics.api.constant.BasicsI18nKey;

import com.youyu.basics.api.meta.model.CustomerServiceConfig;
import com.youyu.basics.api.meta.model.KnowledgeRetrieveConfig;
import com.youyu.common.enums.LabelI18nProxy;
import com.youyu.common.enums.ValueProxy;
import lombok.Getter;

/**
 * meta 配置类型（封闭白名单）。
 * <p>
 * <b>value</b>：落库 {@code yy_meta.meta_type}（SMALLINT），一旦发布不可修改、不可复用；
 * <b>domain</b>：共享表的分区值，取 {@link MetaDomain} 的 value；单领域服务可直接写死字符串；
 * <b>name</b>：枚举常量名，即配置类型的稳定标识；
 * <b>label</b>：管理端展示文案，走 {@link LabelI18nProxy} 的国际化，找不到文案时回退为 key；
 * <b>valueType</b>：该类型配置值的 JSON 目标类型，服务端写入校验与 SDK 读取都按它反序列化。
 * <p>
 * 新增类型只需在这里加常量 + 在两份 messages 里补 label；管理端下拉由
 * {@code CommonController} 统一注册整个枚举，不用再改别处。
 * <p>
 * <b>校验收敛</b>：所有值类型都实现 {@link MetaValue}，服务端反序列化后统一调用
 * {@link MetaValue#validate()}，各类型的业务规则只写在值类里，不用在枚举上再挂一份校验器。
 * <p>
 * <b>为什么用枚举而不是泛型键对象</b>：类型是封闭集合，枚举天然保证「只有声明过的才能用」，
 * 并能直接承载 value / label / valueType；代价是 Java 枚举无法按常量携带不同泛型参数，
 * 所以 SDK 的 {@code get(MetaType)} 返回值只能是「按 valueType 反序列化后的对象」，
 * 调用方赋值类型必须与 {@link #getValueType()} 一致（否则在调用处 ClassCastException）。
 * 服务端写入时会先按 valueType 校验 JSON，正常不会读到错误结构。
 */
@Getter
public enum MetaType implements LabelI18nProxy<MetaType, Integer> {

    /** 客服联系方式（商户级） */
    CUSTOMER_SERVICE(1, BasicsI18nKey.META_TYPE_CUSTOMER_SERVICE, CustomerServiceConfig.class),

    /** AI 知识库检索调优（平台默认层专属，domain=ai） */
    AI_KNOWLEDGE_RETRIEVE(2, MetaDomain.AI.getValue(), BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE,
            KnowledgeRetrieveConfig.class, true);

    /** 枚举常量缓存（避免每次 values() 拷贝） */
    public static final MetaType[] CACHE = values();

    /** 平台默认配置的商户ID（{@code yy_meta.merchant_id = -1}，跨商户兜底；业务侧读取用 {@code MetaClient#getDefault}） */
    public static final long DEFAULT_MERCHANT_ID = -1L;

    private final Integer value;
    private final String domain;
    private final ValueProxy<MetaType, Integer> proxy;
    private final Class<? extends MetaValue> valueType;
    /** 仅允许在平台默认层（{@code merchant_id = -1}）维护，商户层 create / update 拒绝 */
    private final boolean platformDefaultOnly;

    MetaType(Integer value, String domain, String labelCode, Class<? extends MetaValue> valueType,
             boolean platformDefaultOnly) {
        this.value = value;
        this.domain = domain;
        this.proxy = new ValueProxy<>(this, value, labelCode);
        this.valueType = valueType;
        this.platformDefaultOnly = platformDefaultOnly;
    }

    MetaType(Integer value, String domain, String labelCode, Class<? extends MetaValue> valueType) {
        this(value, domain, labelCode, valueType, false);
    }

    /** 默认归入 {@link MetaDomain#BASICS}；多领域类型用 4 参构造显式指定 */
    MetaType(Integer value, String labelCode, Class<? extends MetaValue> valueType) {
        this(value, MetaDomain.BASICS.getValue(), labelCode, valueType, false);
    }

    /**
     * 本地缓存 Key（服务端与 SDK 共用同一套格式）。
     *
     * @param merchantId 商户ID（-1=平台默认，0=平台自营，&gt;0=入驻商户）
     * @return {@code domain:merchantId:metaType}
     */
    public String cacheKey(Long merchantId) {
        return domain + ":" + merchantId + ":" + value;
    }

    /**
     * 按落库值查找类型。
     *
     * @param value 数据库 / 接口中的 {@code meta_type}
     * @return 匹配的类型；不在白名单内时为 {@code null}
     */
    public static MetaType of(Integer value) {
        if (value == null) {
            return null;
        }
        for (MetaType type : CACHE) {
            if (type.value.equals(value)) {
                return type;
            }
        }
        return null;
    }
}
