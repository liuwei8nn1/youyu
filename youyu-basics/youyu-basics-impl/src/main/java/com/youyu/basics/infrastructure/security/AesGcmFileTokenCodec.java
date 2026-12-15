package com.youyu.basics.infrastructure.security;

import com.youyu.basics.api.constant.BasicsErrorCode;
import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.domain.file.FileTokenCodec;
import com.youyu.basics.infrastructure.file.FileStorageProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertBusiness;

/**
 * 文件令牌编解码实现：AES-256-GCM + Base64Url。
 * <p>
 * 与 {@code AesEncryptor}（响应加密，算法固定且需与前端 {@code decrypt.ts} 对齐）刻意分开：
 * 这里不需要前端参与解密，编码用 <b>Base64Url 无填充</b>，保证令牌可直接放 query
 * 而不会出现 {@code +} 被解析成空格的经典问题。
 * <p>
 * 密钥由 {@code youyu.file.token-secret} 提供，经 {@code sha256(secret + "file-token")} 派生为 32 字节；
 * 派生盐固定，避免与响应加密复用同一把密钥。生产环境通过配置中心加密（{@code yy-encr:}）注入。
 */
@Slf4j
@RequiredArgsConstructor
public class AesGcmFileTokenCodec implements FileTokenCodec {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    /** GCM 推荐 IV 长度（字节） */
    private static final int IV_LENGTH = 12;

    private static final int TAG_LENGTH_BITS = 128;

    /** 密钥派生盐：与响应加密隔离 */
    private static final String KEY_SALT = "file-token";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    private final FileStorageProperties properties;

    @Override
    public String sign(String payload) {
        try {
            byte[] iv = new byte[IV_LENGTH];
            SECURE_RANDOM.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] cipherText = cipher.doFinal(payload.getBytes(StandardCharsets.UTF_8));

            byte[] result = new byte[IV_LENGTH + cipherText.length];
            System.arraycopy(iv, 0, result, 0, IV_LENGTH);
            System.arraycopy(cipherText, 0, result, IV_LENGTH, cipherText.length);
            return URL_ENCODER.encodeToString(result);
        } catch (Exception e) {
            throw BusinessFaultException.of(BasicsI18nKey.FILE_TOKEN_CREATE_FAILED);
        }
    }

    @Override
    public String verify(String token) {
        AssertBusiness.assertTrueWithCode(token != null && !token.isBlank(), BasicsErrorCode.FILE_TOKEN_INVALID, BasicsI18nKey.FILE_TOKEN_MISSING);
        try {
            byte[] data = URL_DECODER.decode(token);
            if (data.length <= IV_LENGTH) {
                throw BusinessFaultException.withKey(BasicsErrorCode.FILE_TOKEN_INVALID, BasicsI18nKey.FILE_TOKEN_FORMAT_INVALID);
            }
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(data, 0, iv, 0, IV_LENGTH);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] plain = cipher.doFinal(data, IV_LENGTH, data.length - IV_LENGTH);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (BusinessFaultException e) {
            throw e;
        } catch (Exception e) {
            // GCM 认证失败、Base64 非法等都归为同一类，不区分原因（避免给攻击者反馈）
            log.warn("文件令牌校验失败: {}", e.getClass().getSimpleName());
            throw BusinessFaultException.withKey(BasicsErrorCode.FILE_TOKEN_INVALID, BasicsI18nKey.FILE_TOKEN_INVALID);
        }
    }

    /**
     * 派生 AES-256 密钥。
     * <p>
     * 密钥缺失时<b>直接失败</b>而不是回退到默认值：文件令牌是上传/下载的唯一授权凭证，
     * 用弱密钥签发的令牌等价于没有签名，静默默认值只会在上线后变成安全事件。
     */
    private SecretKeySpec key() throws Exception {
        String secret = properties.getTokenSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "youyu.file.token-secret 未配置：文件令牌密钥必须显式注入（环境变量 FILE_TOKEN_SECRET）");
        }
        byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                .digest((secret + KEY_SALT).getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(keyBytes, "AES");
    }
}
