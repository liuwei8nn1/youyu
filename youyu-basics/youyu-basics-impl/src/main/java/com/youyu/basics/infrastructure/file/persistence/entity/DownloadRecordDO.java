package com.youyu.basics.infrastructure.file.persistence.entity;

import java.io.Serial;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 下载中心记录持久化对象。
 * <p>
 * 状态常量与状态流转（create / markSuccess / markFail）内聚在领域模型
 * {@code com.youyu.basics.domain.file.model.DownloadRecord} 中，本类仅承载数据映射。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_download_record")
public class DownloadRecordDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 用户ID */
    private Long userId;

    /** 导出文件名（含扩展名） */
    private String filename;

    /** 状态：GENERATING-生成中 / SUCCESS-成功 / FAIL-失败 */
    private String status;

    /** 文件大小（字节） */
    private Long size;

    /** 失败原因 */
    private String failReason;

    /** 主类型（领域）：如 user / order / product */
    private String type;

    /** 次类型（可空）：如 user_export / user_import */
    private String subType;

    /** 备注（可空） */
    private String remark;

    /** 关联文件ID（file 表，SUCCESS 必有） */
    private String fileId;

    /** 完成时间 */
    private LocalDateTime finishTime;

    public static final String ID = "id";
    public static final String USER_ID = "user_id";
    public static final String FILENAME = "filename";
    public static final String STATUS = "status";
    public static final String SIZE = "size";
    public static final String FAIL_REASON = "fail_reason";
    public static final String TYPE = "type";
    public static final String SUB_TYPE = "sub_type";
    public static final String REMARK = "remark";
    public static final String FILE_ID = "file_id";
    public static final String FINISH_TIME = "finish_time";
}
