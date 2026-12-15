package com.youyu.basics.sdk.file;

import com.youyu.basics.api.file.DownloadRecordFeignClient;
import com.youyu.basics.api.file.dto.DownloadRecordMarkFailRequest;
import com.youyu.basics.api.file.dto.DownloadRecordRequest;
import com.youyu.common.model.Result;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.export.async.DownloadRecordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 下载中心记录：框架 {@link DownloadRecordService} 的 basics 实现（Feign）。
 * <p>
 * 只负责「创建记录」和「失败回写」；成功回写合并进
 * {@link BasicsExportFileStore#store}，不单独调用。
 * <p>
 * 引了 basics-sdk 的服务，下载中心记录落到 basics 的 {@code yy_download_record} 表，
 * 下载中心归口 basics。未引 basics-sdk 时框架无该 SPI 实现，异步导出不可用（明确报错）。
 */
@Slf4j
@RequiredArgsConstructor
public class BasicsDownloadRecordService implements DownloadRecordService {

    /** 未在 {@code @Export} 标注主类型时的兜底主类型 */
    private static final String DEFAULT_TYPE = "export";

    private final DownloadRecordFeignClient client;

    @Override
    public String create(Long userId, String filename, String type, String subType, String remark) {
        DownloadRecordRequest request = DownloadRecordRequest.of(userId, filename,
                StringUtil.isBlank(type) ? DEFAULT_TYPE : type, subType, remark);
        Result<String> result = client.create(request);
        // 请求是 SDK 组装的有效请求：非成功结果属于远端/契约故障（依赖挂了或状态不允许），
        // 不是「调用方传参错误」——用 AssertParam 会把它伪造成 400，还会污染参数错误面板
        if (result == null || !result.isSuccess()) {
            log.error("下载记录创建失败，userId: {}, filename: {}, code: {}, message: {}",
                    userId, filename,
                    result != null ? result.getCode() : null,
                    result != null ? result.getMessage() : null);
            throw new IllegalStateException("下载记录创建失败: userId=" + userId + ", filename=" + filename);
        }
        return result.getData();
    }

    @Override
    public void markFail(String id, String reason) {
        DownloadRecordMarkFailRequest request = DownloadRecordMarkFailRequest.of(id, reason);
        Result<Boolean> result = client.markFail(request);
        if (result == null || !result.isSuccess()) {
            log.error("下载记录失败回写失败，id: {}, reason: {}, code: {}, message: {}",
                    id, reason,
                    result != null ? result.getCode() : null,
                    result != null ? result.getMessage() : null);
            throw new IllegalStateException("下载记录失败回写失败: id=" + id);
        }
    }
}
