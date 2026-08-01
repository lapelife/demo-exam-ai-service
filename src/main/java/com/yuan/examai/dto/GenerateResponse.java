package com.yuan.examai.dto;

import lombok.Data;

import java.util.List;

@Data
public class GenerateResponse {

    private List<GeneratedQuestionDto> questions;

    /** 原始抽取/粘贴字数（截断前） */
    private int sourceChars;

    /** 实际参与出题的字数 */
    private int usedChars;

    private String model;

    /** true 表示未配置密钥，使用本地 Mock */
    private boolean mock;

    /** 全文切分段数 */
    private int chunkCount;

    /** 实际送入模型的段数 */
    private int usedChunkCount;

    /** 是否因上限截断 */
    private boolean truncated;

    /** 覆盖策略说明 */
    private String coverageNote;
}
