package com.youyu.common.crypto;

/**
 * 字段加解密异常
 * <p>
 * 解密失败一律抛出本异常，<b>不做明文兜底</b>：密钥错误、密文被篡改时静默返回原值，
 * 会让「解密失败」伪装成「数据正常」，问题被一路带到业务层。
 */
public class CryptoException extends RuntimeException {

    public CryptoException(String message) {
        super(message);
    }

    public CryptoException(String message, Throwable cause) {
        super(message, cause);
    }
}
