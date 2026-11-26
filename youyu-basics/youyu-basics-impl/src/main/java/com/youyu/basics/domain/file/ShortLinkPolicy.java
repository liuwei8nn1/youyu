package com.youyu.basics.domain.file;

/**
 * 短链策略（领域值对象）：对外基址、短链本身的有效期上限、跳转时签发的地址有效期、短码长度。
 * <p>
 * 与 {@link FileUploadPolicy} 分开，是因为它服务的是「对外长期链接」这个独立场景，
 * 和上传/下载策略没有耦合。
 *
 * @param publicBaseUrl        对外基址（网关），留空则生成相对路径
 * @param maxTtlSeconds        短链可指定有效期上限（秒）；{@code null} 表示永久，不受此限
 * @param redirectTtlSeconds   跳转时签发的下载地址有效期（秒），要短，够浏览器完成下载即可
 * @param codeLength           短码长度
 */
public record ShortLinkPolicy(String publicBaseUrl, long maxTtlSeconds,
                              long redirectTtlSeconds, int codeLength) {

    public ShortLinkPolicy {
        publicBaseUrl = normalizeBaseUrl(publicBaseUrl);
        if (redirectTtlSeconds <= 0) {
            redirectTtlSeconds = 300;
        }
        if (codeLength < 8) {
            codeLength = 8;
        }
    }

    /**
     * 生成对外短链地址：{@code {base}/f/{code}}。
     */
    public String buildUrl(String code) {
        return publicBaseUrl + "/f/" + code;
    }

    private static String normalizeBaseUrl(String base) {
        if (base == null || base.isBlank()) {
            return "";
        }
        String trimmed = base.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }
}
