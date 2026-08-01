package com.yuan.examai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ArticleSaveRequest {

    @NotBlank(message = "不能为空")
    @Size(max = 200)
    private String title;

    @NotBlank(message = "不能为空")
    private String content;

    @Size(max = 500)
    private String remark;
}
