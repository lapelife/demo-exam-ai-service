package com.yuan.examai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
public class GenerateRequest {

    @NotBlank(message = "不能为空")
    private String article;

    @Min(1)
    @Max(20)
    private Integer count = 5;

    /** 允许的题型；空则三种都可 */
    private List<QuestionType> types;

    @Min(1)
    @Max(100)
    private Integer defaultScore = 10;

    private String tag = "AI生成";
}
