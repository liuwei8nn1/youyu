package com.youyu.basics.api.file.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 批量换取文件访问地址。
 * <p>
 * 列表页、富文本回显等场景一次拿多个，避免 N 次往返。
 */
@Data
@Schema(description = "批量换取文件访问地址")
public class FileUrlBatchRequest {

    /** 文件ID列表 */
    @Schema(description = "文件ID列表")
    private List<String> fileIds;

    /**
     * 访问地址有效期（秒），可空。
     * <p>
     * 不传则用服务端配置的默认值（{@code youyu.file.download-url-ttl-seconds}，默认 1 小时）。
     * 传了就按传入值签发，但不得超过服务端上限
     * （{@code youyu.file.download-url-max-ttl-seconds}，默认 7 天），超过直接报错。
     * <p>
     * 使用场景：把地址写进邮件/短信/第三方系统，需要比默认窗口更长；
     * 若只是页面内展示（如列表头像），不要传，用默认值即可。
     */
    @Schema(description = "访问地址有效期（秒），可空")
    private Long ttlSeconds;
}
