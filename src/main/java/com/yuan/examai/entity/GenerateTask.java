package com.yuan.examai.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "generate_task")
public class GenerateTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long articleId;

    @Column(length = 200)
    private String articleTitle;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private GenerateTaskStatus status = GenerateTaskStatus.PENDING;

    /** 用户请求的最少题量 */
    private Integer requestCount;

    @Column(length = 120)
    private String typesJson;

    private Integer defaultScore;

    @Column(length = 100)
    private String tag;

    /** 是否尽量覆盖全部分段（每段至少出题） */
    private Boolean fullCoverage = true;

    private Integer sourceChars;
    private Integer chunkCount;
    private Integer usedChunkCount;
    private Integer apiCallCount;
    private Integer progress;

    /** 累计消耗 Token（来自模型 usage） */
    private Long promptTokens;
    private Long completionTokens;
    private Long totalTokens;

    @Lob
    private String logsJson;

    @Lob
    private String resultJson;

    @Column(length = 500)
    private String coverageNote;

    @Column(length = 1000)
    private String errorMsg;

    private Boolean mock;

    @Column(length = 64)
    private String model;

    @CreationTimestamp
    private LocalDateTime createTime;

    private LocalDateTime startTime;

    private LocalDateTime finishTime;
}
