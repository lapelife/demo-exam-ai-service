package com.yuan.examai.dto;

import com.yuan.examai.entity.SourceType;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ArticleVo {

    private Long id;
    private String title;
    private SourceType sourceType;
    private String fileName;
    /** 列表可为空；详情返回全文 */
    private String content;
    /** 列表预览前若干字 */
    private String preview;
    private Integer charCount;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
