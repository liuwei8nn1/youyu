package com.youyu.ai.domain.model;

import com.youyu.common.util.StringUtil;

import java.util.List;

/**
 * 当前可检索的知识库清单（名称 / 说明 / 少量 READY 资料标题），供检索规划提示判断
 * 「问题是否落在已有资料范围、该往哪个方向改写」。
 * <p>
 * 只包含当前用户有权访问的库（调用方按 ACL 或评测范围解析），不含无权库；
 * 条目与资料标题都做了截断，避免把规划提示撑大（规划调用本身占首字耗时大头）。
 * <p>
 * {@link #entries()} 只是进入提示的展示条目（最多 {@value #MAX_ENTRIES} 个），
 * 实际检索范围以 {@link #kbIds()} 为准（完整范围，不随展示上限截断，写入轮次上下文快照）。
 */
public record KnowledgeCatalog(List<Entry> entries, List<Long> kbIds) {

    /** 进入规划提示的知识库数量上限 */
    public static final int MAX_ENTRIES = 8;
    /** 单个库说明截断长度 */
    private static final int MAX_DESCRIPTION_CHARS = 100;
    /** 单个库进入提示的资料标题数量上限 */
    public static final int MAX_DOC_TITLES = 5;
    /** 单条资料标题截断长度 */
    private static final int MAX_DOC_TITLE_CHARS = 30;
    /** 整个清单渲染长度上限（含表头） */
    private static final int MAX_RENDERED_CHARS = 800;

    public static final KnowledgeCatalog EMPTY = new KnowledgeCatalog(List.of(), List.of());

    public KnowledgeCatalog {
        entries = entries == null ? List.of() : List.copyOf(entries);
        kbIds = kbIds == null ? List.of() : List.copyOf(kbIds);
    }

    /** 仅从展示条目推导检索范围（简单构造用；正式构建由 Provider 传入完整检索范围） */
    public KnowledgeCatalog(List<Entry> entries) {
        this(entries, entries == null ? List.of() : entries.stream().map(Entry::kbId).toList());
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /** 渲染为规划提示里的「可检索知识库清单」段落 */
    public String renderForPlanner() {
        if (entries.isEmpty()) {
            return "（当前没有可检索的知识库）";
        }
        StringBuilder rendered = new StringBuilder();
        for (Entry entry : entries) {
            if (rendered.length() >= MAX_RENDERED_CHARS) {
                break;
            }
            String line = renderEntry(entry);
            if (rendered.length() > 0) {
                rendered.append('\n');
            }
            rendered.append(line);
        }
        return StringUtil.truncate(rendered.toString(), MAX_RENDERED_CHARS);
    }

    private static String renderEntry(Entry entry) {
        StringBuilder line = new StringBuilder("- ").append(StringUtil.orEmpty(entry.name()));
        String description = entry.description() == null ? "" : entry.description().trim();
        if (!description.isEmpty()) {
            line.append("｜说明：").append(StringUtil.truncate(description, MAX_DESCRIPTION_CHARS));
        }
        List<String> titles = entry.docTitles();
        if (titles != null && !titles.isEmpty()) {
            line.append("｜资料标题：");
            int count = Math.min(titles.size(), MAX_DOC_TITLES);
            for (int i = 0; i < count; i++) {
                if (i > 0) {
                    line.append("、");
                }
                line.append('《').append(StringUtil.truncate(StringUtil.orEmpty(titles.get(i)), MAX_DOC_TITLE_CHARS))
                        .append('》');
            }
        }
        return line.toString();
    }

    /** 单个知识库条目 */
    public record Entry(Long kbId, String name, String description, List<String> docTitles) {
    }
}
