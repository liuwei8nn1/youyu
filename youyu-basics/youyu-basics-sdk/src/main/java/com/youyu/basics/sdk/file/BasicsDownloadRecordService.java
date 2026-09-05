package com.youyu.basics.sdk.file;

import com.youyu.basics.api.file.DownloadRecordFeignClient;
import com.youyu.basics.api.file.dto.DownloadRecordMarkFailRequest;
import com.youyu.basics.api.file.dto.DownloadRecordMarkSuccessRequest;
import com.youyu.basics.api.file.dto.DownloadRecordRequest;
import com.youyu.common.model.Result;
import com.youyu.framework.context.I18N;
import com.youyu.framework.export.async.DownloadRecordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 下载中心记录：框架 {@link DownloadRecordService} 的 basics 实现（Feign）。
 * <p>
 * 引了 basics-sdk 的服务，下载中心记录落到 basics 的 {@code download_record} 表，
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
        DownloadRecordRequest request = new DownloadRecordRequest();
        request.setUserId(userId);
        request.setFilename(filename);
        request.setType(type == null || type.isBlank() ? DEFAULT_TYPE : type);
        request.setSubType(subType);
        request.setRemark(remark);
        Result<String> result = client.create(request);
        I18N.assertTrue(result.isSuccess());
        return result.getData();
    }

    @Override
    public void markSuccess(String id, String fileId, long size) {
        DownloadRecordMarkSuccessRequest request = new DownloadRecordMarkSuccessRequest();
        request.setId(id);
        request.setFileId(fileId);
        request.setSize(size);
        Result<Boolean> result = client.markSuccess(request);
        I18N.assertTrue(result.isSuccess());
    }

    @Override
    public void markFail(String id, String reason) {
        DownloadRecordMarkFailRequest request = new DownloadRecordMarkFailRequest();
        request.setId(id);
        request.setReason(reason);
        Result<Boolean> result = client.markFail(request);
        I18N.assertTrue(result.isSuccess());
    }
}
