package com.youyu.basics.application.file.service;

import com.youyu.common.exception.GenericErrorCode;
import java.util.*;

import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.api.file.dto.*;
import com.youyu.basics.application.file.converter.DownloadRecordConverter;
import com.youyu.basics.application.file.converter.DownloadRecordQueryConverter;
import com.youyu.basics.application.file.dto.DownloadRecordPageQuery;
import com.youyu.basics.domain.file.model.DownloadRecord;
import com.youyu.basics.domain.file.model.File;
import com.youyu.basics.domain.file.repository.DownloadRecordRepository;
import com.youyu.basics.domain.file.repository.FileRepository;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.model.Result;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.datasource.mybatis.Page;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 下载中心记录应用服务。
 * <p>
 * 下载中心管理"被生成的文件 + 归属/进度/来源（type / subType）"，与文件服务同属 basics。
 * 异步导出等场景经本服务登记记录、回写状态。
 * <p>
 * 记录不落库下载地址：凭 fileId 关联 file 表，分页查询时批量换取访问地址填充 VO。
 */
@Slf4j
@Service
public class DownloadRecordApplicationService {

    @Resource
    private DownloadRecordRepository downloadRecordRepository;
    @Resource
    private FileRepository fileRepository;
    @Resource
    private FileUrlService fileUrlService;

    public Result<String> create(DownloadRecordRequest request) {
        DownloadRecord record = DownloadRecord.create(request.getUserId(), request.getFilename(),
                request.getType(), request.getSubType(), request.getRemark());
        downloadRecordRepository.save(record);
        log.info("[download-record] 创建下载记录: id={}, userId={}, filename={}, type={}, subType={}, remark={}",
                record.getId(), request.getUserId(), request.getFilename(),
                request.getType(), request.getSubType(), request.getRemark());
        return Result.success(String.valueOf(record.getId()));
    }

    public Result<Boolean> markSuccess(DownloadRecordMarkSuccessRequest request) {
        DownloadRecord record = downloadRecordRepository.findById(request.getId());
        if (record == null) {
            log.warn("[download-record] 记录不存在，跳过成功回写: id={}", request.getId());
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.DOWNLOAD_RECORD_NOT_FOUND, request.getId());
        }
        record.markSuccess(request.getFileId(), request.getSize());
        downloadRecordRepository.updateById(record);
        log.info("[download-record] 下载成功: id={}, fileId={}, size={}",
                request.getId(), request.getFileId(), request.getSize());
        return Result.success(true);
    }

    public Result<Boolean> markFail(DownloadRecordMarkFailRequest request) {
        DownloadRecord record = downloadRecordRepository.findById(request.getId());
        if (record == null) {
            log.warn("[download-record] 记录不存在，跳过失败回写: id={}", request.getId());
            throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, BasicsI18nKey.DOWNLOAD_RECORD_NOT_FOUND, request.getId());
        }
        record.markFail(request.getReason());
        downloadRecordRepository.updateById(record);
        log.warn("[download-record] 下载失败: id={}, reason={}", request.getId(), request.getReason());
        return Result.success(true);
    }

    /**
     * 下载中心分页查询。
     * <p>
     * url 非落库字段：凭记录的 fileId 批量查 file 表，再<b>实时</b>生成访问地址。
     * 域名变更、网关地址调整、存储迁移都只改文件服务配置，历史记录地址自动跟随。
     */
    public Result<Page<DownloadRecordVO>> pageQuery(Page<?> page, DownloadRecordPageQuery request) {
        Page<DownloadRecord> listPage = downloadRecordRepository.pageQuery(
                page, DownloadRecordQueryConverter.INSTANCE.toQuery(request));

        // 批量查文件表，换取访问地址（带下载令牌，实时签发）
        // 记录里 fileId 存的是字符串（跨端统一），查 file 表前转成雪花 Long，非法值直接跳过
        List<Long> fileIds = listPage.getRecords().stream()
                .map(DownloadRecord::getFileId)
                .filter(id -> !StringUtil.isBlank(id))
                .map(DownloadRecordApplicationService::parseFileId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        List<File> byIds = fileRepository.findPublishedByIds(fileIds);
        HashMap<Long, String> urlMap = new HashMap<>(byIds.size());
        byIds.forEach(file -> urlMap.put(file.getFileId(), fileUrlService.buildUrl(file)));

        Page<DownloadRecordVO> resPage = listPage.transform(r -> {
            DownloadRecordVO vo = DownloadRecordConverter.INSTANCE.toVO(r);
            vo.setUrl(urlMap.get(parseFileId(r.getFileId())));
            return vo;
        });
        return Result.success(resPage);
    }

    /**
     * 记录里的 fileId 是字符串，查文件表需要雪花 Long；非法/空值返回 {@code null} 由调用方过滤。
     */
    private static Long parseFileId(String fileId) {
        if (StringUtil.isBlank(fileId)) {
            return null;
        }
        try {
            return Long.parseLong(fileId.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
