package com.yuan.examai.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yuan.examai.common.PageRequests;
import com.yuan.examai.common.PageResult;
import com.yuan.examai.config.AiProperties;
import com.yuan.examai.dto.ChunkGenerateResult;
import com.yuan.examai.dto.CreateGenerateTaskRequest;
import com.yuan.examai.dto.GenerateTaskVo;
import com.yuan.examai.dto.GeneratedQuestionDto;
import com.yuan.examai.dto.QuestionType;
import com.yuan.examai.dto.TaskLogItem;
import com.yuan.examai.dto.TokenUsage;
import com.yuan.examai.entity.GenerateTask;
import com.yuan.examai.entity.GenerateTaskStatus;
import com.yuan.examai.entity.SourceArticle;
import com.yuan.examai.repository.GenerateTaskRepository;
import com.yuan.examai.repository.SourceArticleRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class GenerateTaskService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final GenerateTaskRepository taskRepository;
    private final SourceArticleRepository articleRepository;
    private final QuestionGenerateService questionGenerateService;
    private final ArticleChunker articleChunker;
    private final PdfTextExtractor pdfTextExtractor;
    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<GenerateTaskRunner> taskRunner;

    public GenerateTaskService(GenerateTaskRepository taskRepository,
                               SourceArticleRepository articleRepository,
                               QuestionGenerateService questionGenerateService,
                               ArticleChunker articleChunker,
                               PdfTextExtractor pdfTextExtractor,
                               AiProperties aiProperties,
                               ObjectMapper objectMapper,
                               ObjectProvider<GenerateTaskRunner> taskRunner) {
        this.taskRepository = taskRepository;
        this.articleRepository = articleRepository;
        this.questionGenerateService = questionGenerateService;
        this.articleChunker = articleChunker;
        this.pdfTextExtractor = pdfTextExtractor;
        this.aiProperties = aiProperties;
        this.objectMapper = objectMapper;
        this.taskRunner = taskRunner;
    }

    @Transactional
    public GenerateTaskVo create(CreateGenerateTaskRequest req) {
        ResolvedArticle resolved = resolveArticle(req);
        GenerateTask task = new GenerateTask();
        task.setArticleId(resolved.articleId());
        task.setArticleTitle(resolved.title());
        task.setStatus(GenerateTaskStatus.PENDING);
        task.setRequestCount(req.getCount() == null ? 5 : req.getCount());
        task.setTypesJson(typesToJson(req.getTypes()));
        task.setDefaultScore(req.getDefaultScore() == null ? 10 : req.getDefaultScore());
        task.setTag(blankToDefault(req.getTag(), resolved.title() != null ? resolved.title() : "AI生成"));
        task.setFullCoverage(req.getFullCoverage() == null || req.getFullCoverage());
        task.setProgress(0);
        task.setApiCallCount(0);
        task.setPromptTokens(0L);
        task.setCompletionTokens(0L);
        task.setTotalTokens(0L);
        task.setSourceChars(resolved.content().length());
        task.setLogsJson("[]");
        task.setResultJson("[]");
        task.setMock(!aiProperties.hasApiKey());
        task.setModel(aiProperties.hasApiKey() ? aiProperties.getModel() : "mock");
        task = taskRepository.save(task);
        final Long taskId = task.getId();
        final String content = resolved.content();
        appendLog(taskId, "任务已创建，等待执行");
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    taskRunner.getObject().run(taskId, content);
                }
            });
        } else {
            taskRunner.getObject().run(taskId, content);
        }
        return get(taskId);
    }

    @Transactional
    public GenerateTaskVo createFromPdf(org.springframework.web.multipart.MultipartFile file,
                                        CreateGenerateTaskRequest req) {
        if (file.getSize() > aiProperties.getMaxFileBytes()) {
            throw new IllegalArgumentException("文件大小不能超过 10MB");
        }
        String content = pdfTextExtractor.extract(file);
        req.setArticle(content);
        if (req.getTag() == null || req.getTag().isBlank()) {
            req.setTag("AI生成");
        }
        return create(req);
    }

    @Transactional(readOnly = true)
    public GenerateTaskVo get(Long id) {
        return toVo(require(id));
    }

    @Transactional(readOnly = true)
    public PageResult<GenerateTaskVo> list(Integer page, Integer size) {
        Pageable pageable = PageRequests.of(page, size);
        Page<GenerateTask> taskPage = taskRepository.findAllByOrderByCreateTimeDesc(pageable);
        return PageResult.of(
                taskPage.getContent().stream().map(this::toVo).toList(),
                taskPage.getTotalElements(),
                pageable.getPageNumber() + 1,
                pageable.getPageSize());
    }

    public void execute(Long taskId, String rawContent) {
        GenerateTask task = taskRepository.findById(taskId).orElse(null);
        if (task == null) {
            return;
        }
        task.setStatus(GenerateTaskStatus.RUNNING);
        task.setStartTime(LocalDateTime.now());
        task.setProgress(1);
        taskRepository.save(task);
        appendLog(taskId, "开始执行异步出题");

        try {
            boolean truncated = rawContent != null && rawContent.length() > aiProperties.getMaxArticleChars();
            String article = questionGenerateService.normalizeArticle(rawContent);
            List<QuestionType> types = parseTypes(task.getTypesJson());
            Set<QuestionType> allowed = questionGenerateService.allowedTypes(types);
            int requestCount = task.getRequestCount() == null ? 5 : task.getRequestCount();
            int score = task.getDefaultScore() == null ? 10 : task.getDefaultScore();
            String tag = task.getTag();
            boolean fullCoverage = task.getFullCoverage() == null || task.getFullCoverage();

            List<String> allChunks = articleChunker.split(
                    article, aiProperties.getChunkSizeChars(), aiProperties.getChunkOverlapChars());
            updateMeta(taskId, allChunks.size(), truncated);

            List<GeneratedQuestionDto> questions;
            if (!aiProperties.hasApiKey()) {
                appendLog(taskId, "未配置密钥，使用 Mock 快速生成");
                int mockCount = resolveTargetCount(requestCount, allChunks.size(), fullCoverage);
                questions = questionGenerateService.mockForCount(article, mockCount, allowed, score, tag);
                bumpUsage(taskId, 0, new TokenUsage());
                setProgress(taskId, 100);
                finishSuccess(taskId, questions, allChunks.size(), Math.min(allChunks.size(), mockCount),
                        "Mock 模式；请求 " + requestCount + " 题，实际 " + questions.size() + " 题；Token 计为 0。",
                        new TokenUsage());
                return;
            }

            int maxChunks = Math.max(1, aiProperties.getMaxChunksAsync());
            List<String> processChunks = allChunks.size() <= maxChunks
                    ? allChunks
                    : articleChunker.pickEvenly(allChunks, maxChunks);
            if (allChunks.size() > maxChunks) {
                appendLog(taskId, "全文 " + allChunks.size() + " 段，超过异步上限 "
                        + maxChunks + "，已均匀抽样 " + processChunks.size() + " 段覆盖全文");
            } else {
                appendLog(taskId, "全文切分为 " + allChunks.size() + " 段，将逐段调用模型以尽量覆盖");
            }

            int targetCount = resolveTargetCount(requestCount, processChunks.size(), fullCoverage);
            int[] alloc = articleChunker.allocateCounts(processChunks, targetCount);
            appendLog(taskId, "计划生成约 " + targetCount + " 题（请求最少 "
                    + requestCount + " 题；全覆盖=" + fullCoverage + "）");

            List<GeneratedQuestionDto> collected = new ArrayList<>();
            Set<String> fingerprints = QuestionDeduplicator.emptyFingerprintSet();
            TokenUsage totalUsage = new TokenUsage();
            int apiCalls = 0;
            int successChunks = 0;
            int skippedDup = 0;

            for (int i = 0; i < processChunks.size(); i++) {
                int need = alloc[i];
                if (need <= 0) {
                    continue;
                }
                appendLog(taskId, "处理分段 " + (i + 1) + "/" + processChunks.size()
                        + "，本段计划 " + need + " 题…");
                try {
                    ChunkGenerateResult part = questionGenerateService.generateForChunk(
                            processChunks.get(i), need, allowed, score, tag, collected);
                    apiCalls++;
                    totalUsage.add(part.getUsage());
                    bumpUsage(taskId, apiCalls, totalUsage);
                    int added = 0;
                    for (GeneratedQuestionDto q : part.getQuestions()) {
                        if (QuestionDeduplicator.tryAdd(q, fingerprints, collected)) {
                            added++;
                        } else {
                            skippedDup++;
                        }
                    }
                    successChunks++;
                    long segTokens = part.getUsage() == null ? 0 : part.getUsage().getTotalTokens();
                    appendLog(taskId, "分段 " + (i + 1) + " 完成，新增 " + added + " 题"
                            + (skippedDup > 0 ? "（累计去重 " + skippedDup + "）" : "")
                            + "，本段 Token " + segTokens + "，累计题 " + collected.size()
                            + " / Token " + totalUsage.getTotalTokens());
                } catch (Exception e) {
                    apiCalls++;
                    bumpUsage(taskId, apiCalls, totalUsage);
                    appendLog(taskId, "分段 " + (i + 1) + " 失败：" + e.getMessage() + "，继续下一段");
                }
                int pct = (int) Math.round((i + 1) * 100.0 / processChunks.size());
                setProgress(taskId, Math.min(99, pct));
            }

            if (collected.isEmpty()) {
                throw new IllegalStateException("所有分段均未生成合法题目");
            }

            String note = "异步全覆盖：原文 " + allChunks.size() + " 段，实际处理 "
                    + processChunks.size() + " 段（成功 " + successChunks + "），API 调用 "
                    + apiCalls + " 次，生成 " + collected.size() + " 题"
                    + (skippedDup > 0 ? "（去重跳过 " + skippedDup + "）" : "")
                    + "，合计 Token " + totalUsage.getTotalTokens()
                    + "（prompt " + totalUsage.getPromptTokens()
                    + " + completion " + totalUsage.getCompletionTokens() + "）"
                    + (truncated ? "；正文曾截断" : "") + "。";
            setProgress(taskId, 100);
            finishSuccess(taskId, collected, allChunks.size(), processChunks.size(), note, totalUsage);
        } catch (Exception e) {
            finishFailed(taskId, e.getMessage() == null ? "任务失败" : e.getMessage());
        }
    }

    private int resolveTargetCount(int requestCount, int chunkCount, boolean fullCoverage) {
        int maxQ = Math.max(1, aiProperties.getMaxQuestionsPerTask());
        if (!fullCoverage) {
            return Math.min(Math.max(1, requestCount), maxQ);
        }
        // 全覆盖：至少每段 1 题，且不少于用户请求题量
        int target = Math.max(requestCount, chunkCount);
        return Math.min(target, maxQ);
    }

    private ResolvedArticle resolveArticle(CreateGenerateTaskRequest req) {
        if (req.getArticleId() != null) {
            SourceArticle a = articleRepository.findById(req.getArticleId())
                    .orElseThrow(() -> new IllegalArgumentException("文章不存在"));
            return new ResolvedArticle(a.getId(), a.getTitle(), a.getContent());
        }
        if (req.getArticle() == null || req.getArticle().isBlank()) {
            throw new IllegalArgumentException("请选择文章库文章或提供正文");
        }
        return new ResolvedArticle(null, "临时文章", req.getArticle().trim());
    }

    private void updateMeta(Long taskId, int chunkCount, boolean truncated) {
        taskRepository.findById(taskId).ifPresent(t -> {
            t.setChunkCount(chunkCount);
            if (truncated) {
                appendLogEntity(t, "正文超过上限，已截断后再分段");
            }
            taskRepository.save(t);
        });
    }

    private synchronized void appendLog(Long taskId, String message) {
        taskRepository.findById(taskId).ifPresent(t -> {
            appendLogEntity(t, message);
            taskRepository.save(t);
        });
    }

    private void appendLogEntity(GenerateTask t, String message) {
        try {
            List<TaskLogItem> logs = readLogs(t.getLogsJson());
            logs.add(new TaskLogItem(LocalDateTime.now().format(TIME_FMT), message));
            if (logs.size() > 200) {
                logs = new ArrayList<>(logs.subList(logs.size() - 200, logs.size()));
            }
            t.setLogsJson(objectMapper.writeValueAsString(logs));
        } catch (Exception ignored) {
            t.setLogsJson("[{\"time\":\"" + LocalDateTime.now().format(TIME_FMT)
                    + "\",\"message\":\"" + message.replace("\"", "'") + "\"}]");
        }
    }

    private synchronized void setProgress(Long taskId, int progress) {
        taskRepository.findById(taskId).ifPresent(t -> {
            t.setProgress(progress);
            taskRepository.save(t);
        });
    }

    private synchronized void bumpUsage(Long taskId, int apiCalls, TokenUsage usage) {
        taskRepository.findById(taskId).ifPresent(t -> {
            t.setApiCallCount(apiCalls);
            if (usage != null) {
                t.setPromptTokens(usage.getPromptTokens());
                t.setCompletionTokens(usage.getCompletionTokens());
                t.setTotalTokens(usage.getTotalTokens());
            }
            taskRepository.save(t);
        });
    }

    private synchronized void finishSuccess(Long taskId,
                                            List<GeneratedQuestionDto> questions,
                                            int chunkCount,
                                            int usedChunks,
                                            String note,
                                            TokenUsage usage) {
        taskRepository.findById(taskId).ifPresent(t -> {
            try {
                t.setResultJson(objectMapper.writeValueAsString(questions));
            } catch (Exception e) {
                t.setResultJson("[]");
            }
            t.setChunkCount(chunkCount);
            t.setUsedChunkCount(usedChunks);
            if (usage != null) {
                t.setPromptTokens(usage.getPromptTokens());
                t.setCompletionTokens(usage.getCompletionTokens());
                t.setTotalTokens(usage.getTotalTokens());
            }
            t.setCoverageNote(note);
            t.setStatus(GenerateTaskStatus.SUCCESS);
            t.setProgress(100);
            t.setFinishTime(LocalDateTime.now());
            appendLogEntity(t, "任务成功，共 " + questions.size() + " 道题，合计 Token "
                    + (usage == null ? 0 : usage.getTotalTokens()));
            taskRepository.save(t);
        });
    }

    private synchronized void finishFailed(Long taskId, String error) {
        taskRepository.findById(taskId).ifPresent(t -> {
            t.setStatus(GenerateTaskStatus.FAILED);
            t.setErrorMsg(error);
            t.setFinishTime(LocalDateTime.now());
            appendLogEntity(t, "任务失败：" + error);
            taskRepository.save(t);
        });
    }

    private GenerateTask require(Long id) {
        return taskRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("任务不存在"));
    }

    private GenerateTaskVo toVo(GenerateTask t) {
        GenerateTaskVo vo = new GenerateTaskVo();
        vo.setId(t.getId());
        vo.setArticleId(t.getArticleId());
        vo.setArticleTitle(t.getArticleTitle());
        vo.setStatus(t.getStatus());
        vo.setRequestCount(t.getRequestCount());
        vo.setTypes(parseTypes(t.getTypesJson()));
        vo.setDefaultScore(t.getDefaultScore());
        vo.setTag(t.getTag());
        vo.setFullCoverage(t.getFullCoverage());
        vo.setSourceChars(t.getSourceChars());
        vo.setChunkCount(t.getChunkCount());
        vo.setUsedChunkCount(t.getUsedChunkCount());
        vo.setApiCallCount(t.getApiCallCount());
        vo.setProgress(t.getProgress() == null ? 0 : t.getProgress());
        vo.setPromptTokens(t.getPromptTokens() == null ? 0L : t.getPromptTokens());
        vo.setCompletionTokens(t.getCompletionTokens() == null ? 0L : t.getCompletionTokens());
        vo.setTotalTokens(t.getTotalTokens() == null ? 0L : t.getTotalTokens());
        vo.setLogs(readLogs(t.getLogsJson()));
        vo.setQuestions(readQuestions(t.getResultJson()));
        vo.setCoverageNote(t.getCoverageNote());
        vo.setErrorMsg(t.getErrorMsg());
        vo.setMock(t.getMock());
        vo.setModel(t.getModel());
        vo.setCreateTime(t.getCreateTime());
        vo.setStartTime(t.getStartTime());
        vo.setFinishTime(t.getFinishTime());
        return vo;
    }

    private List<TaskLogItem> readLogs(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<TaskLogItem>>() {});
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private List<GeneratedQuestionDto> readQuestions(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<GeneratedQuestionDto>>() {});
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private String typesToJson(List<QuestionType> types) {
        if (types == null || types.isEmpty()) {
            return "SINGLE,MULTI,JUDGE";
        }
        return types.stream().map(Enum::name).collect(Collectors.joining(","));
    }

    private List<QuestionType> parseTypes(String typesJson) {
        if (typesJson == null || typesJson.isBlank()) {
            return null;
        }
        List<QuestionType> list = new ArrayList<>();
        for (String p : typesJson.split(",")) {
            String t = p.trim();
            if (!t.isEmpty()) {
                list.add(QuestionType.valueOf(t.toUpperCase()));
            }
        }
        return list.isEmpty() ? null : list;
    }

    private String blankToDefault(String v, String def) {
        return v == null || v.isBlank() ? def : v.trim();
    }

    private record ResolvedArticle(Long articleId, String title, String content) {
    }
}
