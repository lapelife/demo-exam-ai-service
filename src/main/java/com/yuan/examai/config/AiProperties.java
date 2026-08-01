package com.yuan.examai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "ai")
public class AiProperties {

    private String baseUrl = "https://open.bigmodel.cn/api/paas/v4";

    private String apiKey = "";

    private String model = "glm-4-flash";

    private String serviceToken = "";

    /** 单次可处理的最大正文字符数（超出截断） */
    private int maxArticleChars = 500000;

    /** 送入模型的单段大小 */
    private int chunkSizeChars = 5000;

    /** 分段重叠，减少跨段语义断裂 */
    private int chunkOverlapChars = 200;

    /** 同步接口最多处理的分段数 */
    private int maxChunksPerRequest = 20;

    /** 异步全覆盖任务最多处理的分段数（每段可单独调 API） */
    private int maxChunksAsync = 80;

    /** 异步任务生成题目上限（全覆盖时可能抬升至接近分段数） */
    private int maxQuestionsPerTask = 80;

    private long maxFileBytes = 10L * 1024 * 1024;

    private int requestTimeoutSeconds = 90;

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    public boolean hasServiceToken() {
        return serviceToken != null && !serviceToken.isBlank();
    }
}
