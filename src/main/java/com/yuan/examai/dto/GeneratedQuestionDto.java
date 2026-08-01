package com.yuan.examai.dto;

import lombok.Data;

@Data
public class GeneratedQuestionDto {

    private QuestionType type;

    private String content;

    /** JSON 字符串，如 [{"key":"A","text":"..."}] */
    private String options;

    private String answer;

    private Integer score;

    private String tag;
}
