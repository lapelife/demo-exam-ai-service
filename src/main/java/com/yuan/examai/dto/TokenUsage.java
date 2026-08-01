package com.yuan.examai.dto;

import lombok.Data;

@Data
public class TokenUsage {

    private long promptTokens;
    private long completionTokens;
    private long totalTokens;

    public void add(TokenUsage other) {
        if (other == null) {
            return;
        }
        this.promptTokens += other.promptTokens;
        this.completionTokens += other.completionTokens;
        this.totalTokens += other.totalTokens;
    }

    public static TokenUsage of(long prompt, long completion, long total) {
        TokenUsage u = new TokenUsage();
        u.promptTokens = prompt;
        u.completionTokens = completion;
        u.totalTokens = total > 0 ? total : prompt + completion;
        return u;
    }
}
