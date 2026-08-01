package com.yuan.examai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yuan.examai.config.AiProperties;
import com.yuan.examai.dto.ChatResult;
import com.yuan.examai.dto.TokenUsage;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 智谱 OpenAI 兼容 Chat Completions 客户端
 */
@Component
public class ZhipuClient {

    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public ZhipuClient(AiProperties aiProperties, ObjectMapper objectMapper) {
        this.aiProperties = aiProperties;
        this.objectMapper = objectMapper;
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(aiProperties.getRequestTimeoutSeconds()));
        this.restClient = RestClient.builder()
                .baseUrl(trimTrailingSlash(aiProperties.getBaseUrl()))
                .requestFactory(factory)
                .build();
    }

    public ChatResult chat(String systemPrompt, String userPrompt) {
        if (!aiProperties.hasApiKey()) {
            throw new IllegalStateException("未配置 ZHIPU_API_KEY");
        }
        Map<String, Object> body = new HashMap<>();
        body.put("model", aiProperties.getModel());
        body.put("temperature", 0.3);
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));

        try {
            String raw = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Authorization", "Bearer " + aiProperties.getApiKey())
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return parseResponse(raw);
        } catch (RestClientException e) {
            throw new IllegalStateException("调用智谱 API 失败：" + e.getMessage(), e);
        }
    }

    private ChatResult parseResponse(String raw) {
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || content.asText().isBlank()) {
                throw new IllegalStateException("智谱返回内容为空");
            }
            JsonNode usageNode = root.path("usage");
            long prompt = usageNode.path("prompt_tokens").asLong(0);
            long completion = usageNode.path("completion_tokens").asLong(0);
            long total = usageNode.path("total_tokens").asLong(0);
            // 兼容个别网关字段命名
            if (prompt == 0 && usageNode.has("promptTokens")) {
                prompt = usageNode.path("promptTokens").asLong(0);
            }
            if (completion == 0 && usageNode.has("completionTokens")) {
                completion = usageNode.path("completionTokens").asLong(0);
            }
            if (total == 0 && usageNode.has("totalTokens")) {
                total = usageNode.path("totalTokens").asLong(0);
            }
            return new ChatResult(content.asText(), TokenUsage.of(prompt, completion, total));
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("解析智谱响应失败：" + e.getMessage(), e);
        }
    }

    private static String trimTrailingSlash(String url) {
        if (url == null || url.isBlank()) {
            return "";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
