package com.yuan.examai.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

import java.util.List;

@Data
public class GenerateFromArticleRequest {

    @Min(1)
    @Max(50)
    private Integer count = 5;

    private List<QuestionType> types;

    @Min(1)
    @Max(100)
    private Integer defaultScore = 10;

    private String tag = "AI生成";
}
