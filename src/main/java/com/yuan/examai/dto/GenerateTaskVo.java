package com.yuan.examai.dto;

import com.yuan.examai.entity.GenerateTaskStatus;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class GenerateTaskVo {

    private Long id;
    private Long articleId;
    private String articleTitle;
    private GenerateTaskStatus status;
    private Integer requestCount;
    private List<QuestionType> types;
    private Integer defaultScore;
    private String tag;
    private Boolean fullCoverage;
    private Integer sourceChars;
    private Integer chunkCount;
    private Integer usedChunkCount;
    private Integer apiCallCount;
    private Integer progress;
    private Long promptTokens;
    private Long completionTokens;
    private Long totalTokens;
    private List<TaskLogItem> logs = new ArrayList<>();
    private List<GeneratedQuestionDto> questions = new ArrayList<>();
    private String coverageNote;
    private String errorMsg;
    private Boolean mock;
    private String model;
    private LocalDateTime createTime;
    private LocalDateTime startTime;
    private LocalDateTime finishTime;
}
