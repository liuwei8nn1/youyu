package com.youyu.basics.domain.file.repository;

import java.util.Collection;
import java.util.List;

import com.youyu.basics.domain.file.model.File;

/**
 * 文件仓储接口（返回领域模型）。
 * <p>
 * <b>默认只返回 PUBLISHED</b>：{@link #findById} / {@link #findByIds} 会自动过滤掉 PENDING，
 * 避免「还没确认的文件路径为空」漏到业务侧。上传链路需要读 PENDING 时用
 * {@link #findByIdIncludePending}，语义显式，不会误用。
 */
public interface FileRepository {

    /**
     * 保存文件（新建）。
     */
    boolean save(File file);

    /**
     * 按 fileId 查询<b>已发布</b>文件，不存在或未发布返回 {@code null}。
     */
    File findById(Long fileId);

    /**
     * 按 fileId 批量查询<b>已发布</b>文件。
     * <p>
     * 名字不能叫 {@code findByIds}：仓储基类有同签名的 {@code findByIds(Collection<K>)}，
     * 但返回的是 DO 列表，泛型擦除后与领域模型的返回类型冲突，只能改名区分。
     */
    List<File> findPublishedByIds(Collection<Long> fileIds);

    /**
     * 按 fileId 查询，<b>包含 PENDING</b>（仅上传链路使用）。
     */
    File findByIdIncludePending(Long fileId);

    /**
     * 发布：置为 PUBLISHED、回写实测大小、清空过期时间。
     *
     * @return 是否更新成功（记录不存在或已删除时为 false）
     */
    boolean publish(Long fileId, long actualSize);

    /**
     * 续期 PENDING 的过期时间（PUT 成功后调用）。
     *
     * @return 是否更新成功（记录已发布/已删除时为 false）
     */
    boolean renewExpire(Long fileId, long expireAt);

    /**
     * 统计用户当前仍在有效期内的 PENDING 数量（配额检查用）。
     * <p>
     * 只算 {@code expire_at > now}：过期记录即使还没被清理任务扫到，也不再占配额，
     * 避免清理延迟反过来卡住正常用户。
     */
    long countActivePending(Long ownerUserId, long nowSeconds);

    /**
     * 统计用户已发布文件占用的总字节数（容量配额用）。
     * <p>
     * 与 {@link #countActivePending} 是两个不同维度：前者防「反复 presign 不上传」刷临时区，
     * 后者防「反复 presign + confirm」无限占正式区。只有并发数限制时，
     * 一个用户把文件一个一个传满磁盘是完全合法的操作序列。
     */
    long sumPublishedBytes(Long ownerUserId);

    /**
     * 从入参中筛出确实属于指定用户的 fileId（归属校验用）。
     * <p>
     * 只认 {@code owner_user_id = ownerUserId}：owner 为 null 的系统产物（导出报表）
     * 不返回，否则「无主文件人人可用」等于把报表公开。
     *
     * @param ownerUserId 期望归属用户，不允许为 null
     */
    List<Long> findOwnedIds(Collection<Long> fileIds, Long ownerUserId);

    /**
     * 逻辑删除（仅解除业务引用，不删物理文件）。
     */
    void delete(Long fileId);

    /**
     * 查询已过期的 PENDING 记录（清理任务用，按过期时间升序）。
     */
    List<File> findExpiredPending(long expireBefore, int limit);

    /**
     * 查询逻辑删除早于指定时间的记录（清理任务用）。
     * <p>
     * 需绕过 MyBatis-Plus 的逻辑删除自动过滤，因此在 Mapper 里用原生 SQL。
     */
    List<File> findDeletedBefore(long deleteBefore, int limit);

    /**
     * 物理删除一条记录（清理任务专用，PENDING 垃圾记录无保留价值）。
     */
    void removePhysically(Long fileId);
}
