package com.youyu.ai.api.constant.vendor;

import java.util.Map;

/**
 * 厂商参数（{@code vendor_params} JSON 的强类型映射）。
 * <p>
 * 所有厂商的差异项收敛到这一个类里，字段注释写明适用范围：不适用的字段留空即可。
 * 多数厂商表达的是同一个含义（思考字段、流式 usage 等），因此新增厂商通常只需复用已有字段，
 * 确有独有参数时再补字段（或先塞 {@link #extra} 透传）。
 * <p>
 * 反序列化忽略未声明字段（未知 key 直接丢弃）；字段类型不匹配视为参数非法。
 */
public class VendorParams {

    /** 思考内容所在的 metadata key（所有厂商通用）；为空用厂商默认值，仍为空才走通用兜底扫描 */
    private String reasoningKey;

    /** 思考内容口径：CUMULATIVE-每次返回累计全文，DELTA-每次返回新增片段；为空按前缀去重启发式处理 */
    private String reasoningMode;

    /** 是否请求流式 usage（OpenAI 的 stream_options.include_usage），为空默认开启 */
    private Boolean streamUsage;

    /** 是否开启深度思考：仅 DASHSCOPE，对应 enable_thinking */
    private Boolean enableThinking;

    /** 采样 top_k：仅 DASHSCOPE */
    private Integer topK;

    /** 未建模的厂商参数，原样透传给底层客户端 */
    private Map<String, Object> extra;

    public String getReasoningKey() {
        return reasoningKey;
    }

    public void setReasoningKey(String reasoningKey) {
        this.reasoningKey = reasoningKey;
    }

    public String getReasoningMode() {
        return reasoningMode;
    }

    public void setReasoningMode(String reasoningMode) {
        this.reasoningMode = reasoningMode;
    }

    public Boolean getStreamUsage() {
        return streamUsage;
    }

    public void setStreamUsage(Boolean streamUsage) {
        this.streamUsage = streamUsage;
    }

    public Boolean getEnableThinking() {
        return enableThinking;
    }

    public void setEnableThinking(Boolean enableThinking) {
        this.enableThinking = enableThinking;
    }

    public Integer getTopK() {
        return topK;
    }

    public void setTopK(Integer topK) {
        this.topK = topK;
    }

    public Map<String, Object> getExtra() {
        return extra;
    }

    public void setExtra(Map<String, Object> extra) {
        this.extra = extra;
    }
}
