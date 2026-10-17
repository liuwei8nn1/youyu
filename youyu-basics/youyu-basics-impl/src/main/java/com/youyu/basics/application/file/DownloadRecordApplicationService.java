package com.youyu.basics.application.file;

import java.util.HashMap;
import java.util.List;

import com.youyu.basics.api.file.DownloadRecordServiceApi;
import com.youyu.basics.api.file.dto.*;
import com.youyu.basics.application.file.converter.DownloadRecordConverter;
import com.youyu.basics.domain.file.model.DownloadRecord;
import com.youyu.basics.domain.file.model.File;
import com.youyu.basics.domain.file.query.DownloadRecordQuery;
import com.youyu.basics.domain.file.repository.DownloadRecordRepository;
import com.youyu.basics.domain.file.repository.FileRepository;
import com.youyu.common.model.Result;
import com.youyu.common.util.CollectionUtil;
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
public class DownloadRecordApplicationService implements DownloadRecordServiceApi {

    @Resource
    private DownloadRecordRepository downloadRecordRepository;
    @Resource
    private FileRepository fileRepository;

    @Override
    public Result<String> create(DownloadRecordRequest request) {
        DownloadRecord record = DownloadRecord.create(request.getUserId(), request.getFilename(),
                request.getType(), request.getSubType(), request.getRemark());
        downloadRecordRepository.save(record);
        log.info("[download-record] 创建下载记录: id={}, userId={}, filename={}, type={}, subType={}, remark={}",
                record.getId(), request.getUserId(), request.getFilename(),
                request.getType(), request.getSubType(), request.getRemark());
        return Result.success(String.valueOf(record.getId()));
    }

    @Override
    public Result<Boolean> markSuccess(DownloadRecordMarkSuccessRequest request) {
        DownloadRecord record = downloadRecordRepository.findById(request.getId());
        if (record == null) {
            log.warn("[download-record] 记录不存在，跳过成功回写: id={}", request.getId());
            return Result.error("记录不存在");
        }
        record.markSuccess(request.getFileId(), request.getSize());
        downloadRecordRepository.updateById(record);
        log.info("[download-record] 下载成功: id={}, fileId={}, size={}",
                request.getId(), request.getFileId(), request.getSize());
        return Result.success(true);
    }

    @Override
    public Result<Boolean> markFail(DownloadRecordMarkFailRequest request) {
        DownloadRecord record = downloadRecordRepository.findById(request.getId());
        if (record == null) {
            log.warn("[download-record] 记录不存在，跳过失败回写: id={}", request.getId());
            return Result.error("记录不存在");
        }
        record.markFail(request.getReason());
        downloadRecordRepository.updateById(record);
        log.warn("[download-record] 下载失败: id={}, reason={}", request.getId(), request.getReason());
        return Result.success(true);
    }

    /**
     * 下载中心分页查询。
     * <p>
     * url 非落库字段：凭记录的 fileId 批量查 file 表实时填充访问地址，
     * 域名变更/存储迁移只改文件服务配置，历史记录地址自动跟随。
     */
    public Result<Page<DownloadRecordVO>> pageQuery(Page<?> page, DownloadRecordPageQuery request) {
        DownloadRecordQuery query = new DownloadRecordQuery();
        query.setUserId(request.getUserId());
        query.setType(request.getType());
        query.setSubType(request.getSubType());
        Page<DownloadRecord> listPage = downloadRecordRepository.pageQuery(page, query);

        // 批量查文件表，换取访问地址（fileId -> accessUrl）
        List<String> fileIds = CollectionUtil.filterAndMap(listPage.getRecords(), (t) -> !StringUtil.isBlank(t.getFileId()), DownloadRecord::getFileId);
        List<File> byIds = fileRepository.findByIds(fileIds);
        HashMap<String, String> urlMap = CollectionUtil.toFilterHashMap(byIds, (t) -> !StringUtil.isBlank(t.getFileId()), File::getFileId, File::getAccessUrl);

        Page<DownloadRecordVO> resPage = listPage.transform(r -> {
            DownloadRecordVO vo = DownloadRecordConverter.INSTANCE.toVO(r);
            vo.setUrl(urlMap.get(r.getFileId()));
            return vo;
        });
        return Result.success(resPage);
    }
}
