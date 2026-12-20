package com.youyu.ai.domain.service.knowledge;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Markdown 切块器（纯函数）：按标题切节 → 节内按段落聚合成片 → 超长段按句/表格拆 → 相邻重叠 → 末片过短合并。
 * <p>
 * 切片正文保留 Markdown 原样（不含标题行前缀，标题信息放 {@code sectionPath}）；
 * 围栏代码块内的 {@code #} 不作为标题。
 */
public final class MarkdownChunker {

    /** 单节最大标题路径长度（与 DDL section_path VARCHAR(500) 对齐） */
    private static final int MAX_SECTION_PATH = 500;
    /** 重叠起点最近一句话太短时不取，避免只带几个字 */
    private static final int MIN_OVERLAP_CHARS = 10;

    private MarkdownChunker() {
    }

    public record ChunkDraft(String sectionPath, String content) {
    }

    public record ChunkConfig(int targetChars, int maxChars, int overlapChars, int minChars) {
    }

    /**
     * @param markdown 归一化后的 Markdown 全文
     */
    public static List<ChunkDraft> chunk(String markdown, ChunkConfig config) {
        return chunk(markdown, config, null);
    }

    /**
     * @param separator 文档级自定义分隔符（TXT 上传时可选）：非空时先按分隔符切成独立段落，
     *                  段内再按标题 / 段落 / 预算切块，切片不跨分隔符（各段独立合并与重叠）
     */
    public static List<ChunkDraft> chunk(String markdown, ChunkConfig config, String separator) {
        if (markdown == null || markdown.isBlank()) {
            return List.of();
        }
        if (separator == null || separator.isEmpty()) {
            return chunkSingle(markdown, config);
        }
        List<ChunkDraft> all = new ArrayList<>();
        for (String part : markdown.split(Pattern.quote(separator), -1)) {
            if (part.isBlank()) {
                continue;
            }
            all.addAll(chunkSingle(part, config));
        }
        return all;
    }

    private static List<ChunkDraft> chunkSingle(String markdown, ChunkConfig config) {
        int maxChars = Math.max(100, config.maxChars());
        int targetChars = Math.min(Math.max(50, config.targetChars()), maxChars);
        int overlapChars = Math.max(0, Math.min(config.overlapChars(), maxChars / 2));
        int minChars = Math.max(0, Math.min(config.minChars(), targetChars));

        List<ChunkDraft> drafts = new ArrayList<>();
        for (Section section : parseSections(markdown)) {
            List<String> blocks = splitBlocks(section.lines());
            if (blocks.isEmpty()) {
                continue;
            }
            List<String> rawChunks = new ArrayList<>();
            for (String raw : packBlocks(blocks, targetChars, maxChars)) {
                String trimmed = raw.trim();
                if (!trimmed.isEmpty()) {
                    rawChunks.add(trimmed);
                }
            }
            // 末片过短并入上一片：必须在加 overlap 之前合并，避免重叠段被夹在两片中间重复出现
            if (rawChunks.size() > 1) {
                String last = rawChunks.get(rawChunks.size() - 1);
                String prev = rawChunks.get(rawChunks.size() - 2);
                if (last.length() < minChars && prev.length() + 1 + last.length() <= maxChars) {
                    rawChunks.set(rawChunks.size() - 2, prev + "\n" + last);
                    rawChunks.remove(rawChunks.size() - 1);
                }
            }
            List<String> withOverlap = new ArrayList<>(rawChunks.size());
            for (int i = 0; i < rawChunks.size(); i++) {
                String raw = rawChunks.get(i);
                String content = raw;
                if (i > 0 && overlapChars > 0) {
                    String overlap = overlapTail(rawChunks.get(i - 1), overlapChars);
                    if (!overlap.isEmpty()) {
                        content = overlap + "\n" + raw;
                    }
                }
                withOverlap.add(content);
            }
            for (String content : withOverlap) {
                drafts.add(new ChunkDraft(section.path(), content));
            }
        }
        return drafts;
    }

    // ==================== 按标题切节 ====================

    private record Section(String path, List<String> lines) {
    }

    private static List<Section> parseSections(String markdown) {
        String[] lines = markdown.split("\n", -1);
        List<Section> sections = new ArrayList<>();
        String[] stack = new String[3];
        List<String> currentLines = new ArrayList<>();
        boolean inFence = false;

        for (String line : lines) {
            String trimmed = line.trim();
            if (isFenceLine(trimmed)) {
                inFence = !inFence;
                currentLines.add(line);
                continue;
            }
            if (!inFence) {
                int level = headingLevel(trimmed);
                if (level > 0) {
                    sections.add(new Section(joinPath(stack), currentLines));
                    currentLines = new ArrayList<>();
                    String title = trimmed.substring(level).trim();
                    int capped = Math.min(level, 3);
                    stack[capped - 1] = title;
                    for (int i = capped; i < 3; i++) {
                        stack[i] = null;
                    }
                    continue;
                }
            }
            currentLines.add(line);
        }
        sections.add(new Section(joinPath(stack), currentLines));
        return sections.stream().filter(s -> s.lines().stream().anyMatch(l -> !l.isBlank())).toList();
    }

    private static int headingLevel(String trimmed) {
        int count = 0;
        while (count < trimmed.length() && trimmed.charAt(count) == '#') {
            count++;
        }
        if (count == 0 || count > 6) {
            return 0;
        }
        if (count < trimmed.length() && trimmed.charAt(count) != ' ' && trimmed.charAt(count) != '\t') {
            return 0;
        }
        return trimmed.substring(count).isBlank() ? 0 : count;
    }

    private static String joinPath(String[] stack) {
        StringBuilder sb = new StringBuilder();
        for (String part : stack) {
            if (part == null || part.isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(" > ");
            }
            sb.append(part);
        }
        if (sb.length() > MAX_SECTION_PATH) {
            return sb.substring(0, MAX_SECTION_PATH);
        }
        return sb.toString();
    }

    private static boolean isFenceLine(String trimmed) {
        return trimmed.startsWith("```") || trimmed.startsWith("~~~");
    }

    // ==================== 块拆分 ====================

    /**
     * 节内按空行拆段落；围栏代码块整块；连续 {@code |} 行整表一块。
     */
    private static List<String> splitBlocks(List<String> lines) {
        List<String> blocks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inFence = false;
        boolean inTable = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (isFenceLine(trimmed)) {
                if (!inFence) {
                    flush(current, blocks);
                    current.append(line);
                    inFence = true;
                } else {
                    current.append('\n').append(line);
                    inFence = false;
                    flush(current, blocks);
                }
                continue;
            }
            if (inFence) {
                current.append('\n').append(line);
                continue;
            }
            boolean tableLine = trimmed.startsWith("|");
            if (trimmed.isBlank()) {
                flush(current, blocks);
                inTable = false;
                continue;
            }
            if (tableLine) {
                if (!inTable) {
                    flush(current, blocks);
                    inTable = true;
                }
                appendLine(current, line);
                continue;
            }
            if (inTable) {
                flush(current, blocks);
                inTable = false;
            }
            if (isAtomicLine(trimmed)) {
                // 列表项 / 引用块：相邻行属于同一列表块，不拆散
                appendLine(current, line);
            } else if (current.length() > 0 && !isListOrQuoteLast(current)) {
                appendLine(current, line);
            } else {
                if (current.length() > 0 && !isListOrQuoteStart(trimmed) && !isListOrQuoteLast(current)) {
                    current.append('\n').append(line);
                } else {
                    if (!isListOrQuoteStart(trimmed)) {
                        flush(current, blocks);
                    }
                    appendLine(current, line);
                }
            }
        }
        flush(current, blocks);
        return blocks;
    }

    private static void appendLine(StringBuilder sb, String line) {
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(line);
    }

    private static boolean isAtomicLine(String trimmed) {
        return trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ")
                || trimmed.startsWith("> ") || trimmed.matches("^\\d+[.)]\\s+.*");
    }

    private static boolean isListOrQuoteStart(String trimmed) {
        return isAtomicLine(trimmed);
    }

    private static boolean isListOrQuoteLast(StringBuilder sb) {
        if (sb.length() == 0) {
            return false;
        }
        String text = sb.toString();
        int idx = text.lastIndexOf('\n');
        String last = idx < 0 ? text : text.substring(idx + 1);
        return isAtomicLine(last.trim());
    }

    private static void flush(StringBuilder current, List<String> blocks) {
        String block = current.toString().trim();
        if (!block.isEmpty()) {
            blocks.add(block);
        }
        current.setLength(0);
    }

    // ==================== 聚合与超长拆 ====================

    private static List<String> packBlocks(List<String> blocks, int targetChars, int maxChars) {
        List<String> units = new ArrayList<>();
        for (String block : blocks) {
            if (block.length() <= maxChars) {
                units.add(block);
            } else {
                units.addAll(splitOversized(block, maxChars));
            }
        }
        List<String> chunks = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        for (String unit : units) {
            if (buf.length() == 0) {
                buf.append(unit);
            } else if (buf.length() + 2 + unit.length() <= targetChars) {
                buf.append("\n\n").append(unit);
            } else {
                chunks.add(buf.toString());
                buf = new StringBuilder(unit);
            }
            if (buf.length() >= targetChars) {
                chunks.add(buf.toString());
                buf.setLength(0);
            }
        }
        if (buf.length() > 0) {
            chunks.add(buf.toString());
        }
        return chunks;
    }

    private static List<String> splitOversized(String block, int maxChars) {
        if (isTableBlock(block)) {
            return splitTable(block, maxChars);
        }
        return splitBySentences(block, maxChars);
    }

    private static boolean isTableBlock(String block) {
        String[] lines = block.split("\n");
        if (lines.length < 2) {
            return false;
        }
        return lines[0].trim().startsWith("|") && lines[1].trim().startsWith("|");
    }

    /**
     * 整表超过 max-chars：按数据行拆，每片重复表头两行（列头 + 分隔行）。
     */
    private static List<String> splitTable(String block, int maxChars) {
        String[] lines = block.split("\n");
        List<String> headerLines = new ArrayList<>();
        int dataStart = 0;
        if (lines.length > 0 && lines[0].trim().startsWith("|")) {
            headerLines.add(lines[0]);
            dataStart = 1;
        }
        if (lines.length > 1 && isSeparatorRow(lines[1])) {
            headerLines.add(lines[1]);
            dataStart = 2;
        }
        String header = String.join("\n", headerLines);
        List<String> pieces = new ArrayList<>();
        StringBuilder current = new StringBuilder(header);
        for (int i = dataStart; i < lines.length; i++) {
            String row = lines[i];
            if (current.length() > header.length() && current.length() + 1 + row.length() > maxChars) {
                pieces.add(current.toString());
                current = new StringBuilder(header);
            }
            if (current.length() + 1 + row.length() <= maxChars) {
                if (!header.isEmpty() || current.length() > 0) {
                    current.append('\n');
                }
                current.append(row);
                continue;
            }
            // 单行放进表头后仍超长：拆成多片，每片都重复表头两行
            pieces.addAll(splitOversizedTableRow(row, header, maxChars));
        }
        if (current.length() > header.length()) {
            pieces.add(current.toString());
        }
        return pieces.stream().filter(p -> !p.isBlank()).toList();
    }

    private static List<String> splitOversizedTableRow(String row, String header, int maxChars) {
        List<String> pieces = new ArrayList<>();
        int headerOverhead = header.isEmpty() ? 0 : header.length() + 1;
        int room = maxChars - headerOverhead;
        if (room <= 10) {
            // 极端情况：表头本身接近或超过上限，无法重复表头，退化为不重复表头按上限切，避免死循环
            for (int from = 0; from < row.length(); from += maxChars) {
                pieces.add(row.substring(from, Math.min(from + maxChars, row.length())));
            }
            return pieces;
        }
        for (int from = 0; from < row.length(); from += room) {
            String part = row.substring(from, Math.min(from + room, row.length()));
            pieces.add(header.isEmpty() ? part : header + "\n" + part);
        }
        return pieces;
    }

    private static boolean isSeparatorRow(String line) {
        String trimmed = line.trim();
        return trimmed.matches("^\\|?(\\s*:?-{2,}:?\\s*\\|)+\\s*:?-{2,}:?\\s*\\|?$");
    }

    private static List<String> splitBySentences(String block, int maxChars) {
        List<String> sentences = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        block.codePoints().forEach(cp -> {
            current.appendCodePoint(cp);
            if (isSentenceEnd(cp) || cp == '\n') {
                sentences.add(current.toString());
                current.setLength(0);
            }
        });
        if (current.length() > 0) {
            sentences.add(current.toString());
        }
        List<String> pieces = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        for (String sentence : sentences) {
            if (sentence.length() > maxChars) {
                if (buf.length() > 0) {
                    pieces.add(buf.toString().trim());
                    buf.setLength(0);
                }
                for (int from = 0; from < sentence.length(); from += maxChars) {
                    pieces.add(sentence.substring(from, Math.min(from + maxChars, sentence.length())).trim());
                }
                continue;
            }
            if (buf.length() + sentence.length() <= maxChars) {
                buf.append(sentence);
            } else {
                if (buf.length() > 0) {
                    pieces.add(buf.toString().trim());
                }
                buf = new StringBuilder(sentence);
            }
        }
        if (buf.length() > 0) {
            pieces.add(buf.toString().trim());
        }
        return pieces.stream().filter(p -> !p.isBlank()).toList();
    }

    private static boolean isSentenceEnd(int cp) {
        return cp == '。' || cp == '！' || cp == '？' || cp == '；' || cp == '!' || cp == '?' || cp == ';';
    }

    // ==================== 重叠 ====================

    /**
     * 取上一片尾部最多 overlap-chars 字，起点对齐句首（丢弃开头半句）。
     */
    private static String overlapTail(String previousChunk, int overlapChars) {
        if (previousChunk == null || previousChunk.isEmpty() || overlapChars <= 0) {
            return "";
        }
        String trimmed = previousChunk.trim();
        if (trimmed.length() <= overlapChars) {
            return trimmed;
        }
        String tail = trimmed.substring(trimmed.length() - overlapChars);
        for (int i = 0; i < tail.length() - 1; i++) {
            char ch = tail.charAt(i);
            if (isSentenceEnd(ch) || ch == '\n') {
                String candidate = tail.substring(i + 1).trim();
                if (candidate.length() >= MIN_OVERLAP_CHARS) {
                    return candidate;
                }
                return "";
            }
        }
        return "";
    }
}