package com.youyu.basics.domain.file;

/**
 * 文件令牌编解码（上传与下载共用加解密实现，载荷不同）。
 * <p>
 * 承载「服务端签发的、客户端无法篡改的」一段 JSON：
 * <ul>
 *   <li><b>上传令牌</b>：只含 {@code fileId}。槽位信息在 {@code yy_file} 的 PENDING 记录里，
 *       令牌不带任何会随字段增加而膨胀的内容；归属与有效期一律读库校验。</li>
 *   <li><b>下载令牌</b>：{@code fileId + 有效期}。下载端点匿名且不参与验签，
 *       令牌本身就是唯一授权凭证，因此有效期必须自带。</li>
 * </ul>
 * <b>为什么下载不落 Redis</b>：长期有效的 URL 若逐条缓存，只增不减纯占内存；
 * 而无状态令牌在这一侧没有任何运维成本。
 * <p>
 * 安全边界：AES-GCM 保证密文不可篡改、不可伪造；有效期由下载载荷里的 {@code exp} 保证。
 * 因此令牌泄露等价于"有限时间内可用一次上传/下载"，与对象存储的预签名 URL 同级别。
 */
public interface FileTokenCodec {

    /**
     * 编码载荷（JSON）为 URL 安全的令牌。
     * <p>
     * 输出只含 {@code A-Za-z0-9-_}，可直接放 query，不需要额外转义。
     */
    String sign(String payload);

    /**
     * 解码令牌，返回原始 JSON。
     *
     * @throws com.youyu.common.exception.BusinessFaultException 令牌非法、被篡改或格式不符
     */
    String verify(String token);
}
