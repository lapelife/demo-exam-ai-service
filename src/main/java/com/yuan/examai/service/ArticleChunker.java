package com.yuan.examai.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 将长文按段落优先切分为可送入模型的片段，并支持均匀抽样以覆盖全文。
 */
@Component
public class ArticleChunker {

    public List<String> split(String article, int chunkSize, int overlap) {
        if (article == null || article.isBlank()) {
            return List.of();
        }
        String text = article.trim();
        if (chunkSize <= 0 || text.length() <= chunkSize) {
            return List.of(text);
        }
        int safeOverlap = Math.max(0, Math.min(overlap, chunkSize / 4));
        List<String> paragraphs = splitParagraphs(text);
        List<String> chunks = new ArrayList<>();
        StringBuilder buf = new StringBuilder();

        for (String p : paragraphs) {
            if (p.length() > chunkSize) {
                if (!buf.isEmpty()) {
                    chunks.add(buf.toString().trim());
                    buf.setLength(0);
                }
                chunks.addAll(hardSplit(p, chunkSize, safeOverlap));
                continue;
            }
            if (buf.length() + p.length() + 1 > chunkSize && !buf.isEmpty()) {
                String current = buf.toString().trim();
                chunks.add(current);
                buf.setLength(0);
                if (safeOverlap > 0 && current.length() > safeOverlap) {
                    buf.append(current.substring(current.length() - safeOverlap)).append('\n');
                }
            }
            if (!buf.isEmpty()) {
                buf.append('\n');
            }
            buf.append(p);
        }
        if (!buf.isEmpty()) {
            chunks.add(buf.toString().trim());
        }
        return chunks.isEmpty() ? List.of(text) : chunks;
    }

    /**
     * 从全部片段中均匀选取 target 个，保证覆盖文首/文中/文末。
     */
    public List<String> pickEvenly(List<String> chunks, int target) {
        if (chunks == null || chunks.isEmpty() || target <= 0) {
            return List.of();
        }
        if (target >= chunks.size()) {
            return new ArrayList<>(chunks);
        }
        List<String> selected = new ArrayList<>(target);
        for (int i = 0; i < target; i++) {
            int idx = (int) Math.round(i * (chunks.size() - 1.0) / (target - 1.0));
            selected.add(chunks.get(idx));
        }
        return selected;
    }

    /**
     * 按片段长度比例分配题量，保证每个被选片段至少 1 题（当 count >= 片段数时）。
     */
    public int[] allocateCounts(List<String> chunks, int totalCount) {
        int n = chunks.size();
        int[] alloc = new int[n];
        if (n == 0 || totalCount <= 0) {
            return alloc;
        }
        if (n == 1) {
            alloc[0] = totalCount;
            return alloc;
        }
        if (totalCount <= n) {
            // 题量少于片段：均匀抽 totalCount 个片段各出 1 题（调用方应先 pickEvenly）
            for (int i = 0; i < totalCount; i++) {
                alloc[i] = 1;
            }
            return alloc;
        }
        long sumLen = 0;
        for (String c : chunks) {
            sumLen += Math.max(1, c.length());
        }
        int assigned = 0;
        for (int i = 0; i < n; i++) {
            alloc[i] = 1; // 保底
            assigned++;
        }
        int remain = totalCount - assigned;
        double[] weights = new double[n];
        for (int i = 0; i < n; i++) {
            weights[i] = Math.max(1, chunks.get(i).length()) * 1.0 / sumLen;
        }
        int extraSum = 0;
        for (int i = 0; i < n; i++) {
            int extra = (int) Math.floor(remain * weights[i]);
            alloc[i] += extra;
            extraSum += extra;
        }
        remain = totalCount - assigned - extraSum;
        int idx = 0;
        while (remain > 0) {
            alloc[idx % n]++;
            remain--;
            idx++;
        }
        return alloc;
    }

    private List<String> splitParagraphs(String text) {
        String[] parts = text.split("\\R{2,}");
        List<String> list = new ArrayList<>();
        for (String p : parts) {
            String t = p.trim();
            if (!t.isEmpty()) {
                list.add(t);
            }
        }
        if (list.isEmpty()) {
            list.add(text);
        }
        return list;
    }

    private List<String> hardSplit(String text, int chunkSize, int overlap) {
        List<String> list = new ArrayList<>();
        int step = Math.max(1, chunkSize - overlap);
        for (int i = 0; i < text.length(); i += step) {
            int end = Math.min(text.length(), i + chunkSize);
            list.add(text.substring(i, end));
            if (end >= text.length()) {
                break;
            }
        }
        return list;
    }
}
