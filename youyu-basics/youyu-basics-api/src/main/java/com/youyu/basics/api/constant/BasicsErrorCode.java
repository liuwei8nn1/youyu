package com.youyu.basics.api.constant;

import com.youyu.common.exception.ErrorCode;
import com.youyu.common.exception.Fault;

/**
 * basics 域专属错误码（码段 2xx）。
 * <p>
 * 只放文件 / 消息 / 元数据里真正属于 basics 域的失败。跨服务同语义的失败复用
 * {@link com.youyu.common.exception.GenericErrorCode}：数据不存在 → {@code RESOURCE_NOT_FOUND}，
 * 当前状态不允许 → {@code STATE_NOT_ALLOWED}，已存在 → {@code RESOURCE_ALREADY_EXISTS}，
 * 具体提示用 {@code withKey(code, key)} 覆盖文案。
 */
public enum BasicsErrorCode implements ErrorCode {

    /** 文件访问链接（下载地址 / 短链）已过期 */
    FILE_LINK_EXPIRED("400201", BasicsI18nKey.FILE_DOWNLOAD_URL_EXPIRED, Fault.BUSINESS),

    /** 存储空间不足 / 已满 */
    FILE_STORAGE_INSUFFICIENT("400202", BasicsI18nKey.FILE_STORAGE_INSUFFICIENT, Fault.BUSINESS),

    /** 文件令牌无效：格式非法 / 已篡改 / 类型不符 / 载荷不完整 */
    FILE_TOKEN_INVALID("400203", BasicsI18nKey.FILE_TOKEN_INVALID, Fault.BUSINESS),
    ;

    private final String code;
    private final String msgKey;
    private final Fault fault;

    BasicsErrorCode(String code, String msgKey, Fault fault) {
        this.code = code;
        this.msgKey = msgKey;
        this.fault = fault;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String msgKey() {
        return msgKey;
    }

    @Override
    public Fault fault() {
        return fault;
    }
}