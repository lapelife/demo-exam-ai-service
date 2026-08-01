package com.yuan.examai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

import java.util.List;

@Data
public class CreateGenerateTaskRequest {

    /** 优先：从文章库取正文 */
    private Long articleId;

    /** 未传 articleId 时可用临时正文 */
    private String article;

    @Min(1)
    @Max(50)
    private Integer count = 5;

    private List<QuestionType> types;

    @Min(1)
    @Max(100)
    private Integer defaultScore = 10;

    private String tag = "AI生成";

    /** 默认 true：异步遍历全部分段，尽量每段都出题 */
    private Boolean fullCoverage = true;
}
