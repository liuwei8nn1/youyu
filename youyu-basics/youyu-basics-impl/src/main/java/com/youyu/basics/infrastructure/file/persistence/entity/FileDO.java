package com.youyu.basics.infrastructure.file.persistence.entity;

import java.io.Serial;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 文件持久化对象。
 * <p>
 * 领域行为（创建/删除校验）内聚在领域模型 {@code com.youyu.basics.domain.file.model.File} 中，
 * 本类仅承载数据映射。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_file")
public class FileDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 文件ID */
    private String fileId;

    /** 文件名称 */
    private String fileName;

    /** 文件大小（字节） */
    private Long fileSize;

    /** 文件类型（MIME） */
    private String contentType;

    /** 存储相对路径 */
    private String storagePath;

    /** 外网访问地址 */
    private String accessUrl;

    public static final String FILE_ID = "file_id";
}
