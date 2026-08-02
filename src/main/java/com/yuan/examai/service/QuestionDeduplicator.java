package com.yuan.examai.service;

import com.yuan.examai.dto.GeneratedQuestionDto;
import com.yuan.examai.dto.QuestionType;

import java.text.Normalizer;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 题目去重：规范化题干后精确匹配，并对高度相似题干做近重复判定。
 */
public final class QuestionDeduplicator {

    /** 字符 bigram Jaccard 阈值，高于此视为近重复 */
    private static final double NEAR_DUP_THRESHOLD = 0.88;

    private QuestionDeduplicator() {
    }

    public static String normalizeStem(String content) {
        if (content == null) {
            return "";
        }
        String s = Normalizer.normalize(content, Normalizer.Form.NFKC);
        s = s.toLowerCase(Locale.ROOT);
        // 去空白、常见标点与装饰符号，保留字母数字与汉字等
        s = s.replaceAll("[\\s\\p{Punct}\\p{IsPunctuation}·•…—–～~「」『』【】（）()《》<>\"'“”‘’、，。！？；：]+", "");
        return s;
    }

    public static String fingerprint(QuestionType type, String content) {
        String t = type == null ? "?" : type.name();
        return t + "|" + normalizeStem(content);
    }

    public static String fingerprint(GeneratedQuestionDto q) {
        if (q == null) {
            return "";
        }
        return fingerprint(q.getType(), q.getContent());
    }

    public static boolean isNearDuplicate(String stemA, String stemB) {
        String a = normalizeStem(stemA);
        String b = normalizeStem(stemB);
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        if (a.equals(b)) {
            return true;
        }
        // 一方完全包含另一方且较短者足够长，视为改写/扩写重复
        int minLen = Math.min(a.length(), b.length());
        if (minLen >= 8 && (a.contains(b) || b.contains(a))) {
            return true;
        }
        return bigramJaccard(a, b) >= NEAR_DUP_THRESHOLD;
    }

    /** 与已有题目（同题型）是否重复或高度相似 */
    public static boolean conflictsWith(GeneratedQuestionDto q, Collection<GeneratedQuestionDto> existing) {
        if (q == null || q.getContent() == null || q.getContent().isBlank()) {
            return true;
        }
        if (existing == null || existing.isEmpty()) {
            return false;
        }
        String stem = normalizeStem(q.getContent());
        for (GeneratedQuestionDto other : existing) {
            if (other == null || other.getType() != q.getType()) {
                continue;
            }
            if (isNearDuplicate(stem, other.getContent())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 尝试将题目加入集合；若与 bucket 内题目重复则返回 false。
     */
    public static boolean tryAdd(GeneratedQuestionDto q, Set<String> fingerprints, List<GeneratedQuestionDto> bucket) {
        if (q == null || q.getContent() == null || q.getContent().isBlank()) {
            return false;
        }
        String fp = fingerprint(q);
        if (fingerprints.contains(fp) || conflictsWith(q, bucket)) {
            return false;
        }
        fingerprints.add(fp);
        bucket.add(q);
        return true;
    }

    public static Set<String> emptyFingerprintSet() {
        return new HashSet<>();
    }

    private static double bigramJaccard(String a, String b) {
        Set<String> ba = bigrams(a);
        Set<String> bb = bigrams(b);
        if (ba.isEmpty() || bb.isEmpty()) {
            return 0;
        }
        int inter = 0;
        for (String x : ba) {
            if (bb.contains(x)) {
                inter++;
            }
        }
        int union = ba.size() + bb.size() - inter;
        return union == 0 ? 0 : (double) inter / union;
    }

    private static Set<String> bigrams(String s) {
        Set<String> set = new HashSet<>();
        if (s.length() < 2) {
            set.add(s);
            return set;
        }
        for (int i = 0; i < s.length() - 1; i++) {
            set.add(s.substring(i, i + 2));
        }
        return set;
    }
}
