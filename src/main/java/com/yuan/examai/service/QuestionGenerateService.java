package com.yuan.examai.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yuan.examai.config.AiProperties;
import com.yuan.examai.dto.ChatResult;
import com.yuan.examai.dto.ChunkGenerateResult;
import com.yuan.examai.dto.GenerateRequest;
import com.yuan.examai.dto.GenerateResponse;
import com.yuan.examai.dto.GeneratedQuestionDto;
import com.yuan.examai.dto.QuestionType;
import com.yuan.examai.dto.TokenUsage;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class QuestionGenerateService {

    private static final String SYSTEM_PROMPT =
            "你是考试出题助手。根据用户提供的文章内容出题。"
                    + "严格只输出一个 JSON 数组，不要 Markdown 代码块，不要其它说明文字。"
                    + "数组长度必须恰好等于用户要求的题目数量，一道不能少、一道不能多。"
                    + "数组元素字段："
                    + "type: SINGLE | MULTI | JUDGE；"
                    + "content: 题干字符串；"
                    + "options: 数组，元素为 {\"key\":\"A\",\"text\":\"...\"}，判断题固定 A=正确、B=错误；"
                    + "answer: 单选/判断为单个 key（A 或 B）；多选必须至少两个正确答案，逗号分隔且按字母序，如 A,C。"
                    + "题目必须依据文章事实，干扰项合理，不要超纲，题干不要重复。";

    /** 补齐题量的最大轮次（含首轮） */
    private static final int MAX_FILL_ROUNDS = 4;

    private final AiProperties aiProperties;
    private final ZhipuClient zhipuClient;
    private final ObjectMapper objectMapper;
    private final ArticleChunker articleChunker;

    public QuestionGenerateService(AiProperties aiProperties,
                                   ZhipuClient zhipuClient,
                                   ObjectMapper objectMapper,
                                   ArticleChunker articleChunker) {
        this.aiProperties = aiProperties;
        this.zhipuClient = zhipuClient;
        this.objectMapper = objectMapper;
        this.articleChunker = articleChunker;
    }

    public GenerateResponse generate(GenerateRequest request) {
        int originalChars = request.getArticle() == null ? 0 : request.getArticle().trim().length();
        boolean truncated = originalChars > aiProperties.getMaxArticleChars();
        String article = normalizeArticle(request.getArticle());
        int count = request.getCount() == null ? 5 : request.getCount();
        int score = request.getDefaultScore() == null ? 10 : request.getDefaultScore();
        String tag = (request.getTag() == null || request.getTag().isBlank()) ? "AI生成" : request.getTag().trim();
        Set<QuestionType> allowed = resolveTypes(request.getTypes());

        List<String> allChunks = articleChunker.split(
                article, aiProperties.getChunkSizeChars(), aiProperties.getChunkOverlapChars());

        GenerateResponse response = new GenerateResponse();
        response.setSourceChars(originalChars);
        response.setUsedChars(article.length());
        response.setTruncated(truncated);
        response.setChunkCount(allChunks.size());
        response.setModel(aiProperties.hasApiKey() ? aiProperties.getModel() : "mock");
        response.setMock(!aiProperties.hasApiKey());

        List<GeneratedQuestionDto> questions;
        if (!aiProperties.hasApiKey()) {
            questions = mockQuestions(article, count, allowed, score, tag);
            response.setUsedChunkCount(Math.min(allChunks.size(), Math.max(1, count)));
            response.setCoverageNote(buildCoverageNote(allChunks.size(), response.getUsedChunkCount(), truncated, true));
        } else {
            ChunkPlan plan = planChunks(allChunks, count);
            response.setUsedChunkCount(plan.chunks.size());
            response.setCoverageNote(buildCoverageNote(allChunks.size(), plan.chunks.size(), truncated, false));
            questions = generateByChunks(plan, allowed, score, tag, count);
        }
        response.setQuestions(questions);
        return response;
    }

    private record ChunkPlan(List<String> chunks, int[] allocations) {
    }

    private ChunkPlan planChunks(List<String> allChunks, int count) {
        int maxChunks = Math.max(1, aiProperties.getMaxChunksPerRequest());
        List<String> selected;
        if (allChunks.size() <= 1) {
            selected = allChunks;
        } else if (count >= allChunks.size()) {
            // 题量足够：尽量每段都出题；段数过多则均匀抽样 maxChunks 段再分配
            selected = allChunks.size() <= maxChunks
                    ? allChunks
                    : articleChunker.pickEvenly(allChunks, maxChunks);
        } else {
            // 题量少于段数：均匀抽 count 段（且不超过 maxChunks），每段 1 题，保证文首/中/末覆盖
            int pick = Math.min(count, maxChunks);
            selected = articleChunker.pickEvenly(allChunks, pick);
        }
        int[] alloc = articleChunker.allocateCounts(selected, count);
        return new ChunkPlan(selected, alloc);
    }

    private List<GeneratedQuestionDto> generateByChunks(ChunkPlan plan,
                                                        Set<QuestionType> allowed,
                                                        int score,
                                                        String tag,
                                                        int totalCount) {
        List<GeneratedQuestionDto> collected = new ArrayList<>();
        Set<String> fingerprints = QuestionDeduplicator.emptyFingerprintSet();
        Exception last = null;

        for (int i = 0; i < plan.chunks.size(); i++) {
            int need = plan.allocations[i];
            if (need <= 0) {
                continue;
            }
            try {
                ChunkGenerateResult part = generateExactCount(
                        plan.chunks.get(i), need, allowed, score, tag, collected, true);
                for (GeneratedQuestionDto q : part.getQuestions()) {
                    if (!QuestionDeduplicator.tryAdd(q, fingerprints, collected)) {
                        continue;
                    }
                    if (collected.size() >= totalCount) {
                        return new ArrayList<>(collected.subList(0, totalCount));
                    }
                }
            } catch (Exception e) {
                last = e;
            }
        }

        // 段级失败后，用已收集题干对最长段再补一轮
        if (collected.size() < totalCount && !plan.chunks.isEmpty()) {
            String longest = plan.chunks.stream()
                    .max(java.util.Comparator.comparingInt(String::length))
                    .orElse(plan.chunks.get(0));
            try {
                ChunkGenerateResult fill = generateExactCount(
                        longest, totalCount - collected.size(), allowed, score, tag, collected, true);
                for (GeneratedQuestionDto q : fill.getQuestions()) {
                    if (!QuestionDeduplicator.tryAdd(q, fingerprints, collected)) {
                        continue;
                    }
                    if (collected.size() >= totalCount) {
                        break;
                    }
                }
            } catch (Exception e) {
                last = e;
            }
        }

        if (collected.size() < totalCount) {
            String detail = last == null ? "长文分段出题后题量仍不足" : last.getMessage();
            throw new IllegalStateException(
                    "仅生成 " + collected.size() + "/" + totalCount + " 道合法题目，请重试。原因：" + detail);
        }
        return new ArrayList<>(collected.subList(0, totalCount));
    }

    private String buildCoverageNote(int totalChunks, int usedChunks, boolean truncated, boolean mock) {
        StringBuilder sb = new StringBuilder();
        if (mock) {
            sb.append("Mock 模式未真实分段调用模型。");
        }
        if (truncated) {
            sb.append("正文超过处理上限，已截断后再分段。");
        }
        if (totalChunks <= 1) {
            sb.append("短文单段出题。");
        } else {
            sb.append("全文切分为 ").append(totalChunks).append(" 段，实际抽样 ")
                    .append(usedChunks).append(" 段均匀覆盖文首/文中/文末后出题。");
            if (usedChunks < totalChunks) {
                sb.append("题量或分段上限不足覆盖每一段，已按位置均匀抽样。");
            }
        }
        return sb.toString();
    }

    /**
     * 对单段正文按题量生成；校验丢题后自动补生成，直到凑满或达到轮次上限。
     */
    /**
     * 异步任务按段调用：允许少量不足，有题即返回；零题才抛错。同时汇总本段 Token。
     */
    public ChunkGenerateResult generateForChunk(String article,
                                                int count,
                                                Set<QuestionType> allowed,
                                                int score,
                                                String tag,
                                                List<GeneratedQuestionDto> globalAlready) {
        return generateExactCount(article, count, allowed, score, tag, globalAlready, false);
    }

    public Set<QuestionType> allowedTypes(List<QuestionType> types) {
        return resolveTypes(types);
    }

    public List<GeneratedQuestionDto> mockForCount(String article,
                                                   int count,
                                                   Set<QuestionType> allowed,
                                                   int score,
                                                   String tag) {
        return mockQuestions(article, count, allowed, score, tag);
    }

    private ChunkGenerateResult generateExactCount(String article,
                                                   int count,
                                                   Set<QuestionType> allowed,
                                                   int score,
                                                   String tag,
                                                   List<GeneratedQuestionDto> globalAlready,
                                                   boolean strict) {
        List<GeneratedQuestionDto> collected = new ArrayList<>();
        Set<String> fingerprints = QuestionDeduplicator.emptyFingerprintSet();
        if (globalAlready != null) {
            for (GeneratedQuestionDto q : globalAlready) {
                fingerprints.add(QuestionDeduplicator.fingerprint(q));
            }
        }
        TokenUsage usage = new TokenUsage();
        Exception last = null;

        for (int round = 0; round < MAX_FILL_ROUNDS && collected.size() < count; round++) {
            int need = count - collected.size();
            int ask = Math.min(Math.max(need + 2, need), 20);
            List<GeneratedQuestionDto> avoid = new ArrayList<>();
            if (globalAlready != null) {
                avoid.addAll(globalAlready);
            }
            avoid.addAll(collected);
            String userPrompt = buildUserPrompt(article, ask, allowed, avoid);
            try {
                ChatResult chat = zhipuClient.chat(SYSTEM_PROMPT, userPrompt);
                usage.add(chat.getUsage());
                List<GeneratedQuestionDto> parsed = parseQuestions(chat.getContent());
                List<GeneratedQuestionDto> valid = normalizeAndValidate(parsed, allowed, score, tag, ask);
                for (GeneratedQuestionDto q : valid) {
                    if (QuestionDeduplicator.conflictsWith(q, globalAlready)) {
                        continue;
                    }
                    if (!QuestionDeduplicator.tryAdd(q, fingerprints, collected)) {
                        continue;
                    }
                    if (collected.size() >= count) {
                        break;
                    }
                }
            } catch (Exception e) {
                last = e;
            }
        }

        if (collected.isEmpty()) {
            String detail = last == null ? "模型返回题量不足或题目格式不合法" : last.getMessage();
            throw new IllegalStateException("本段未生成合法题目：" + detail);
        }
        if (strict && collected.size() < count) {
            String detail = last == null ? "模型返回题量不足或题目格式不合法" : last.getMessage();
            throw new IllegalStateException(
                    "仅生成 " + collected.size() + "/" + count + " 道合法题目，请重试。原因：" + detail);
        }
        int n = Math.min(count, collected.size());
        return new ChunkGenerateResult(new ArrayList<>(collected.subList(0, n)), usage);
    }

    private String buildUserPrompt(String article,
                                   int count,
                                   Set<QuestionType> allowed,
                                   List<GeneratedQuestionDto> already) {
        String types = allowed.stream().map(Enum::name).collect(Collectors.joining(","));
        StringBuilder sb = new StringBuilder();
        sb.append("以下是长文的一个片段。请仅基于该片段生成恰好 ").append(count)
                .append(" 道题目（JSON 数组长度必须是 ").append(count)
                .append("），考查本片段中的关键事实与概念。题型只能从 [").append(types)
                .append("] 中选择，尽量覆盖多种题型。\n");
        if (already != null && !already.isEmpty()) {
            sb.append("以下题干已存在，请勿重复或高度相似：\n");
            int limit = Math.min(already.size(), 30);
            for (int i = 0; i < limit; i++) {
                sb.append("- ").append(already.get(i).getContent()).append('\n');
            }
        }
        sb.append("---文章片段开始---\n").append(article).append("\n---文章片段结束---");
        return sb.toString();
    }

    String normalizeArticle(String article) {
        if (article == null || article.isBlank()) {
            throw new IllegalArgumentException("文章内容不能为空");
        }
        String trimmed = article.trim().replace("\u0000", "");
        int max = aiProperties.getMaxArticleChars();
        if (trimmed.length() > max) {
            return trimmed.substring(0, max);
        }
        return trimmed;
    }

    private Set<QuestionType> resolveTypes(List<QuestionType> types) {
        if (types == null || types.isEmpty()) {
            return EnumSet.allOf(QuestionType.class);
        }
        return EnumSet.copyOf(types);
    }

    List<GeneratedQuestionDto> parseQuestions(String raw) {
        String json = unwrapJson(raw);
        try {
            JsonNode node = objectMapper.readTree(json);
            if (!node.isArray()) {
                throw new IllegalArgumentException("模型未返回 JSON 数组");
            }
            List<GeneratedQuestionDto> list = new ArrayList<>();
            for (JsonNode item : node) {
                GeneratedQuestionDto dto = new GeneratedQuestionDto();
                dto.setType(QuestionType.valueOf(item.path("type").asText().trim().toUpperCase(Locale.ROOT)));
                dto.setContent(item.path("content").asText("").trim());
                JsonNode optionsNode = item.get("options");
                if (optionsNode != null && optionsNode.isArray()) {
                    dto.setOptions(objectMapper.writeValueAsString(optionsNode));
                } else if (optionsNode != null && optionsNode.isTextual()) {
                    dto.setOptions(optionsNode.asText());
                } else {
                    dto.setOptions("[]");
                }
                dto.setAnswer(item.path("answer").asText("").trim());
                list.add(dto);
            }
            return list;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("解析题目 JSON 失败：" + e.getMessage(), e);
        }
    }

    private String unwrapJson(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("模型返回为空");
        }
        String text = raw.trim();
        if (text.startsWith("```")) {
            int firstNl = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstNl > 0 && lastFence > firstNl) {
                text = text.substring(firstNl + 1, lastFence).trim();
            }
        }
        int start = text.indexOf('[');
        int end = text.lastIndexOf(']');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return text;
    }

    List<GeneratedQuestionDto> normalizeAndValidate(List<GeneratedQuestionDto> raw,
                                                    Set<QuestionType> allowed,
                                                    int score,
                                                    String tag,
                                                    int count) {
        List<GeneratedQuestionDto> result = new ArrayList<>();
        for (GeneratedQuestionDto q : raw) {
            if (q.getType() == null || !allowed.contains(q.getType())) {
                continue;
            }
            if (q.getContent() == null || q.getContent().isBlank()) {
                continue;
            }
            List<Map<String, String>> options = parseOptions(q.getOptions());
            if (q.getType() == QuestionType.JUDGE) {
                options = List.of(
                        Map.of("key", "A", "text", "正确"),
                        Map.of("key", "B", "text", "错误")
                );
            }
            if (options.isEmpty()) {
                continue;
            }
            options = reletter(options);
            String answer = normalizeAnswer(q.getType(), q.getAnswer(), options);
            if (answer == null) {
                continue;
            }
            GeneratedQuestionDto out = new GeneratedQuestionDto();
            out.setType(q.getType());
            out.setContent(q.getContent().trim());
            try {
                out.setOptions(objectMapper.writeValueAsString(options));
            } catch (Exception e) {
                continue;
            }
            out.setAnswer(answer);
            out.setScore(score);
            out.setTag(tag);
            result.add(out);
            if (result.size() >= count) {
                break;
            }
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("未能得到合法题目，请缩短文章或调整题型后重试");
        }
        return result;
    }

    private List<Map<String, String>> parseOptions(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return List.of();
        }
        try {
            List<Map<String, String>> list = objectMapper.readValue(
                    optionsJson, new TypeReference<List<Map<String, String>>>() {});
            List<Map<String, String>> cleaned = new ArrayList<>();
            for (Map<String, String> opt : list) {
                if (opt == null) {
                    continue;
                }
                String text = opt.get("text");
                if (text == null || text.isBlank()) {
                    continue;
                }
                cleaned.add(Map.of(
                        "key", opt.getOrDefault("key", ""),
                        "text", text.trim()
                ));
            }
            return cleaned;
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<Map<String, String>> reletter(List<Map<String, String>> options) {
        List<Map<String, String>> result = new ArrayList<>();
        for (int i = 0; i < options.size(); i++) {
            result.add(Map.of(
                    "key", String.valueOf((char) ('A' + i)),
                    "text", options.get(i).get("text")
            ));
        }
        return result;
    }

    private String normalizeAnswer(QuestionType type, String answer, List<Map<String, String>> options) {
        Set<String> keys = options.stream().map(o -> o.get("key")).collect(Collectors.toCollection(LinkedHashSet::new));
        if (answer == null || answer.isBlank()) {
            return null;
        }
        String cleaned = answer.trim();
        // 判断题常见中文答案映射
        if (type == QuestionType.JUDGE) {
            if ("正确".equals(cleaned) || "对".equals(cleaned) || "true".equalsIgnoreCase(cleaned)
                    || "T".equalsIgnoreCase(cleaned) || "YES".equalsIgnoreCase(cleaned)) {
                cleaned = "A";
            } else if ("错误".equals(cleaned) || "错".equals(cleaned) || "false".equalsIgnoreCase(cleaned)
                    || "F".equalsIgnoreCase(cleaned) || "NO".equalsIgnoreCase(cleaned)) {
                cleaned = "B";
            }
        }
        cleaned = cleaned.toUpperCase(Locale.ROOT).replace(" ", "");
        cleaned = cleaned.replace("选项", "");
        if (type == QuestionType.MULTI) {
            Set<String> parts = new LinkedHashSet<>();
            for (String p : cleaned.split("[,，、;；/|]+")) {
                String key = p.trim();
                if (key.isEmpty()) {
                    continue;
                }
                // 支持 "ABC" 连写
                if (key.length() > 1 && key.chars().allMatch(c -> c >= 'A' && c <= 'Z')) {
                    for (char c : key.toCharArray()) {
                        String k = String.valueOf(c);
                        if (keys.contains(k)) {
                            parts.add(k);
                        }
                    }
                    continue;
                }
                if (!keys.contains(key)) {
                    return null;
                }
                parts.add(key);
            }
            if (parts.size() < 2) {
                return null;
            }
            return String.join(",", parts);
        }
        String key = cleaned.split("[,，]")[0].trim();
        if (!keys.contains(key)) {
            return null;
        }
        return key;
    }

    List<GeneratedQuestionDto> mockQuestions(String article,
                                             int count,
                                             Set<QuestionType> allowed,
                                             int score,
                                             String tag) {
        String snippet = article.length() > 40 ? article.substring(0, 40) + "…" : article;
        List<QuestionType> cycle = new ArrayList<>(allowed);
        List<GeneratedQuestionDto> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            QuestionType type = cycle.get(i % cycle.size());
            GeneratedQuestionDto q = new GeneratedQuestionDto();
            q.setType(type);
            q.setScore(score);
            q.setTag(tag);
            if (type == QuestionType.JUDGE) {
                q.setContent("（Mock）根据文章，下列说法正确：" + snippet);
                q.setOptions("[{\"key\":\"A\",\"text\":\"正确\"},{\"key\":\"B\",\"text\":\"错误\"}]");
                q.setAnswer("A");
            } else if (type == QuestionType.MULTI) {
                q.setContent("（Mock）关于文章内容，下列哪些正确？（多选）片段：" + snippet);
                q.setOptions("[{\"key\":\"A\",\"text\":\"与文章主题相关\"},{\"key\":\"B\",\"text\":\"完全无关的内容\"},"
                        + "{\"key\":\"C\",\"text\":\"可从文中推断\"},{\"key\":\"D\",\"text\":\"文中明确否定的内容\"}]");
                q.setAnswer("A,C");
            } else {
                q.setContent("（Mock）下列哪项最符合文章主旨？片段：" + snippet);
                q.setOptions("[{\"key\":\"A\",\"text\":\"与文章主题一致\"},{\"key\":\"B\",\"text\":\"无关干扰项1\"},"
                        + "{\"key\":\"C\",\"text\":\"无关干扰项2\"},{\"key\":\"D\",\"text\":\"无关干扰项3\"}]");
                q.setAnswer("A");
            }
            list.add(q);
        }
        return list;
    }
}
