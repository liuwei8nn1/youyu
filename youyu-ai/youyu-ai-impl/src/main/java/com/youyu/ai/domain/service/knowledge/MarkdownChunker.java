package com.youyu.ai.domain.service.knowledge;

import java.util.ArrayList;
import java.util.List;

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
        if (markdown == null || markdown.isBlank()) {
            return List.of();
        }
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
            List<String> rawChunks = packBlocks(blocks, targetChars, maxChars);
            List<String> withOverlap = new ArrayList<>(rawChunks.size());
            for (int i = 0; i < rawChunks.size(); i++) {
                String raw = rawChunks.get(i).trim();
                if (raw.isEmpty()) {
                    continue;
                }
                String content = raw;
                if (i > 0 && overlapChars > 0 && !withOverlap.isEmpty()) {
                    String overlap = overlapTail(rawChunks.get(i - 1), overlapChars);
                    if (!overlap.isEmpty()) {
                        content = overlap + "\n" + raw;
                    }
                }
                if (!content.isBlank()) {
                    withOverlap.add(content);
                }
            }
            // 末片过短并入上一片；合并后长度不能超过 max + overlap
            if (withOverlap.size() > 1) {
                String last = withOverlap.get(withOverlap.size() - 1);
                String prev = withOverlap.get(withOverlap.size() - 2);
                if (last.length() < minChars && prev.length() + 1 + last.length() <= maxChars + overlapChars) {
                    withOverlap.set(withOverlap.size() - 2, prev + "\n" + last);
                    withOverlap.remove(withOverlap.size() - 1);
                }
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
            String candidate = current + "\n" + row;
            if (candidate.length() <= maxChars) {
                current.append('\n').append(row);
                continue;
            }
            if (current.length() > header.length()) {
                pieces.add(current.toString());
                current = new StringBuilder(header);
            }
            if (current.length() + 1 + row.length() <= maxChars) {
                current.append('\n').append(row);
            } else {
                // 单行超长：强制切片，第一片仍带上表头
                String prefix = current.toString();
                String rest = row;
                boolean first = true;
                while (!rest.isEmpty()) {
                    String head = first ? prefix + "\n" : "";
                    int room = maxChars - head.length();
                    if (room <= 10) {
                        pieces.add(prefix);
                        prefix = header;
                        first = false;
                        continue;
                    }
                    int cut = Math.min(room, rest.length());
                    pieces.add(head + rest.substring(0, cut));
                    rest = rest.substring(cut);
                    first = false;
                }
                current = new StringBuilder();
            }
        }
        if (current.length() > 0) {
            pieces.add(current.toString());
        }
        return pieces.stream().filter(p -> !p.isBlank()).toList();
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