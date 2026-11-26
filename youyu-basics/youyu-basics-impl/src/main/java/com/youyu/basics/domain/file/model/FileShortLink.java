package com.youyu.basics.domain.file.model;

/**
 * 文件短链领域模型。
 * <p>
 * 解决的问题：对象存储的预签名地址最长 7 天（S3 硬限制），本地下载令牌也不适合签发长期地址
 * （无状态、签发后不可吊销）。短链把「长期可用」和「短期授权」解耦：
 * <ul>
 *   <li>对外给出 {@code /f/{code}}，<b>可以永久有效</b>；</li>
 *   <li>访问时才 302 到一个几十分钟内有效的签名地址；</li>
 *   <li>随时可撤销（逻辑删除），撤销后立即失效 —— 这是长期 URL 必须有的能力。</li>
 * </ul>
 * 短链本身不含任何签名，安全性来自「短码不可枚举 + 可撤销 + 可审计」。
 */
public class FileShortLink {

    /** 主键 */
    private Long id;
    /** 短码（随机 Base62），对外唯一标识 */
    private String code;
    /** 关联文件ID */
    private Long fileId;
    /** 创建者（撤销鉴权用） */
    private Long ownerUserId;
    /** 失效时间戳（秒）；{@code null} = 永久，只能靠撤销下线 */
    private Long expireAt;
    /** 累计跳转次数 */
    private Long accessCount;
    /** 备注（用途说明） */
    private String remark;

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public Long getFileId() {
        return fileId;
    }

    public Long getOwnerUserId() {
        return ownerUserId;
    }

    public Long getExpireAt() {
        return expireAt;
    }

    public Long getAccessCount() {
        return accessCount;
    }

    public String getRemark() {
        return remark;
    }

    /** 是否已过期（{@code expireAt} 为空表示永久）。 */
    public boolean isExpired(long nowSeconds) {
        return expireAt != null && expireAt > 0 && expireAt < nowSeconds;
    }

    /** 是否属于指定用户（{@code ownerUserId} 为空视为无主，不允许普通用户操作）。 */
    public boolean isOwnedBy(Long userId) {
        return ownerUserId != null && ownerUserId.equals(userId);
    }

    /**
     * 换一个短码（唯一索引冲突时重试用）。
     */
    public void regenerateCode(String newCode) {
        this.code = newCode;
    }

    /**
     * 新建待落库的短链。
     *
     * @param code        短码
     * @param fileId      关联文件
     * @param ownerUserId 创建者
     * @param expireAt    失效时间戳（秒），{@code null} 表示永久
     * @param remark      用途备注，可空
     */
    public static FileShortLink create(String code, Long fileId, Long ownerUserId,
                                       Long expireAt, String remark) {
        FileShortLink link = new FileShortLink();
        link.code = code;
        link.fileId = fileId;
        link.ownerUserId = ownerUserId;
        link.expireAt = expireAt;
        link.accessCount = 0L;
        link.remark = remark;
        return link;
    }

    /**
     * 从持久化状态重建（仅 persistence converter 使用）。
     */
    public static FileShortLink restore(Long id, String code, Long fileId, Long ownerUserId,
                                        Long expireAt, Long accessCount, String remark) {
        FileShortLink link = new FileShortLink();
        link.id = id;
        link.code = code;
        link.fileId = fileId;
        link.ownerUserId = ownerUserId;
        link.expireAt = expireAt;
        link.accessCount = accessCount;
        link.remark = remark;
        return link;
    }
}
