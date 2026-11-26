package com.youyu.basics.domain.file.model;

import com.youyu.basics.domain.file.FileState;

/**
 * 文件领域模型（充血）。
 * <p>
 * 承载文件元信息与存储定位（storagePath / storeType）；
 * <b>不承载访问地址</b>：URL 由文件服务在查询时实时生成，域名或存储迁移不需要刷历史数据。
 * <p>
 * <b>生命周期</b>：{@link FileState#PENDING} →（confirm 校验通过）→ {@link FileState#PUBLISHED}。
 * 只有 PUBLISHED 之后内容才不可变：fileId 一旦发布，指向的内容不再改变，业务侧「换文件」
 * 必须新建 fileId，这样多个业务对象共享同一 fileId 时不会被误删。
 * <p>
 * fileId 即数据库主键（雪花算法），对外传输统一用字符串形式，避免 JS `Number` 精度丢失。
 */
public class File {

    /** 文件ID（＝表主键，雪花） */
    private Long fileId;
    /** 文件名称 */
    private String fileName;
    /** 文件大小（字节）；PENDING 阶段可能只有客户端声明值或为空 */
    private Long fileSize;
    /** 文件类型（MIME） */
    private String contentType;
    /** 存储相对路径（删除时凭此定位） */
    private String storagePath;
    /** 归属用户（上传者） */
    private Long ownerUserId;
    /** 商户ID（可空） */
    private Long merchantId;
    /** 业务类型（avatar / product / export ...） */
    private String businessType;
    /** 存储类型（local / s3 ...） */
    private String storeType;
    /** 状态：PENDING / PUBLISHED */
    private String state;
    /** PENDING 状态的过期时间戳（秒）；PUBLISHED 后为空 */
    private Long expireAt;

    public Long getFileId() {
        return fileId;
    }

    public String getFileName() {
        return fileName;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public String getContentType() {
        return contentType;
    }

    public String getStoragePath() {
        return storagePath;
    }

    public Long getOwnerUserId() {
        return ownerUserId;
    }

    public Long getMerchantId() {
        return merchantId;
    }

    public String getBusinessType() {
        return businessType;
    }

    public String getStoreType() {
        return storeType;
    }

    public String getState() {
        return state;
    }

    public Long getExpireAt() {
        return expireAt;
    }

    // ==================== 状态判定 ====================

    /** 是否已发布（业务可见） */
    public boolean isPublished() {
        return FileState.PUBLISHED.equals(state);
    }

    /** 是否待确认 */
    public boolean isPending() {
        return FileState.PENDING.equals(state);
    }

    /**
     * PENDING 是否已过期。
     * <p>
     * expireAt 为空视为不过期（防御：正常 PENDING 一定带过期时间）。
     */
    public boolean isExpired(long nowSeconds) {
        return expireAt != null && expireAt > 0 && expireAt < nowSeconds;
    }

    /** 删除时是否允许清理存储文件 */
    public boolean hasStorage() {
        return storagePath != null && !storagePath.isBlank();
    }

    // ==================== 工厂与状态流转 ====================

    /**
     * 新建待确认文件（presign 落库入口）。
     *
     * @param fileId       文件ID（雪花，应用层生成）
     * @param fileName     原始文件名
     * @param declaredSize 客户端声明的大小，可为空
     * @param contentType  已确定的 MIME
     * @param storagePath  发布后的目标相对路径（此时文件还在临时区）
     * @param ownerUserId  上传者
     * @param merchantId   商户ID，可空
     * @param businessType 业务类型
     * @param storeType    存储类型
     * @param expireAt     PENDING 过期时间戳（秒）
     */
    public static File pending(Long fileId, String fileName, Long declaredSize, String contentType,
                               String storagePath, Long ownerUserId, Long merchantId,
                               String businessType, String storeType, long expireAt) {
        File file = new File();
        file.fileId = fileId;
        file.fileName = fileName;
        file.fileSize = declaredSize;
        file.contentType = contentType;
        file.storagePath = storagePath;
        file.ownerUserId = ownerUserId;
        file.merchantId = merchantId;
        file.businessType = businessType;
        file.storeType = storeType;
        file.state = FileState.PENDING;
        file.expireAt = expireAt;
        return file;
    }

    /**
     * 直接发布（内部导出产物：服务端自己写文件，无需两段确认）。
     */
    public static File published(Long fileId, String fileName, long fileSize, String contentType,
                                 String storagePath, Long ownerUserId, Long merchantId,
                                 String businessType, String storeType) {
        File file = new File();
        file.fileId = fileId;
        file.fileName = fileName;
        file.fileSize = fileSize;
        file.contentType = contentType;
        file.storagePath = storagePath;
        file.ownerUserId = ownerUserId;
        file.merchantId = merchantId;
        file.businessType = businessType;
        file.storeType = storeType;
        file.state = FileState.PUBLISHED;
        return file;
    }

    /**
     * 校验通过并发布：以存储侧实测大小为准，清空过期时间。
     *
     * @param actualSize 存储侧实测字节数（不信任客户端声明值）
     */
    public void publish(long actualSize) {
        if (isPublished()) {
            return;
        }
        this.state = FileState.PUBLISHED;
        this.fileSize = actualSize;
        this.expireAt = null;
    }

    /**
     * 续期：PUT 成功后调用，把确认窗口与传输窗口分开。
     * <p>
     * 只对 PENDING 生效；已发布/已过期的记录不动。
     *
     * @return 是否实际续期
     */
    public boolean renew(long newExpireAt, long nowSeconds) {
        if (!isPending() || isExpired(nowSeconds)) {
            return false;
        }
        this.expireAt = newExpireAt;
        return true;
    }

    /**
     * 从持久化状态重建领域模型（仅 persistence converter 使用）。
     */
    public static File restore(Long fileId, String fileName, Long fileSize, String contentType,
                               String storagePath, Long ownerUserId, Long merchantId, String businessType,
                               String storeType, String state, Long expireAt) {
        File file = new File();
        file.fileId = fileId;
        file.fileName = fileName;
        file.fileSize = fileSize;
        file.contentType = contentType;
        file.storagePath = storagePath;
        file.ownerUserId = ownerUserId;
        file.merchantId = merchantId;
        file.businessType = businessType;
        file.storeType = storeType;
        file.state = state;
        file.expireAt = expireAt;
        return file;
    }
}
