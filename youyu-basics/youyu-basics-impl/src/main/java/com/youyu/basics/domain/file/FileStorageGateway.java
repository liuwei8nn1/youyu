package com.youyu.basics.domain.file;

import java.io.IOException;
import java.io.InputStream;

/**
 * 文件存储网关：屏蔽本地目录与对象存储的差异。
 * <p>
 * 三段式上传的存储侧能力拆成四步，本地与对象存储各实现一遍：
 * <ol>
 *   <li>{@link #createUploadSlot}：给客户端一个可上传的地址（本地 POST 中转走网关 / 对象存储签预签名 PUT 直传）；</li>
 *   <li>{@link #receive}：本地实现流式落临时区；对象存储直连时不经过此步；</li>
 *   <li>{@link #verifyAndPublish}：校验大小与文件头，通过后转正式可访问状态；</li>
 *   <li>{@link #discard}：失败或放弃时清理临时产物。</li>
 * </ol>
 * 目标路径由应用层在建槽位前算好并落库（{@code yy_file.storage_path}），
 * 因此本接口不负责编路径规则之外的任何元信息。
 */
public interface FileStorageGateway {

    /** 存储类型标识，落库到 {@code store_type}（local / s3 ...）。 */
    String storageType();

    /**
     * 计算正式区相对路径：{businessType}/{ownerUserId}/{yyyyMM}/{fileId}{ext}。
     * <p>
     * 由应用层在 presign 时调用并落库，保证「建槽位」与「发布」用同一条路径。
     */
    String buildStoragePath(Long fileId, String fileName, String businessType, Long ownerUserId);

    /**
     * 建上传槽位：本地把令牌拼进网关 URL，对象存储签发预签名地址。
     *
     * @param uploadToken 应用层签发的上传令牌（本地实现拼进 URL；对象存储可忽略）
     */
    UploadSlot createUploadSlot(Long fileId, String uploadToken);

    /**
     * 接收上传字节（本地模式；对象存储直连时不经过本方法）。
     * <p>
     * 实现必须流式写入并计数截断：超过 {@code maxSize} 立即中断并删除残片，
     * 不能先把整个 body 读进内存。
     *
     * @param fileId        文件ID（临时区文件名）
     * @param maxSize       本次允许的最大字节数
     * @param contentLength 客户端声明的长度，{@code <=0} 表示未知（分块传输）
     */
    void receive(Long fileId, InputStream content, long contentLength, long maxSize) throws IOException;

    /**
     * 校验并发布：校验大小 / Content-Type / 文件头（magic number），通过后转为正式可访问状态。
     * <p>
     * 校验不通过抛 {@link com.youyu.common.exception.BusinessFaultException}，调用方负责 {@link #discard}。
     *
     * @param fileId      文件ID
     * @param storagePath 目标相对路径（presign 时算好并落库）
     * @param fileName    原始文件名（用于取扩展名）
     * @param maxSize     允许的最大字节数
     * @return 存储侧实测的字节数（不信任客户端声明值）
     */
    long verifyAndPublish(Long fileId, String storagePath, String fileName, long maxSize);

    /**
     * 丢弃临时产物（未确认、校验失败、落库失败时调用）。
     */
    void discard(Long fileId);

    /**
     * 同步存储（内部导出：服务端自己产出文件，无需两段确认）。
     *
     * @param contentLength 内容字节数；对象存储必须已知才能流式 PUT（不缓冲进内存）
     */
    StoredFile store(Long fileId, String fileName, String contentType, String businessType,
                     Long ownerUserId, long contentLength, InputStream content) throws IOException;

    /**
     * 打开读取流（调用方负责关闭）。
     */
    InputStream openStream(String storagePath) throws IOException;

    /**
     * 生成访问地址。
     * <p>
     * 两种形态由实现自己决定，调用方不感知：
     * <ul>
     *   <li>本地：网关的令牌地址，服务端读盘透传；</li>
     *   <li>S3：默认直连（预签名 GET），服务端不占带宽；配 {@code direct-download=false} 时
     *       退回网关令牌地址。</li>
     * </ul>
     * {@code downloadToken} 是网关令牌，只有需要走服务端时才用得上；{@code storagePath}
     * 只有对象存储签预签名 GET 时才用得上 —— 两边各取所需，签名一次就能覆盖两种形态。
     *
     * @param downloadToken 下载令牌（自带有效期与签名，构成唯一授权凭证）
     * @param ttlSeconds    访问地址有效期，对象存储实现需据此签 {@code X-Amz-Expires}
     */
    String buildAccessUrl(Long fileId, String storagePath, String downloadToken, long ttlSeconds);

    /**
     * 删除正式区物理文件（不存在时静默跳过）。
     */
    void delete(String storagePath);

    /**
     * 同步存储结果。
     */
    record StoredFile(String storagePath) {
    }
}
