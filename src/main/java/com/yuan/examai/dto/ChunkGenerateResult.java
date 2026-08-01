package com.yuan.examai.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChunkGenerateResult {

    private List<GeneratedQuestionDto> questions = new ArrayList<>();
    private TokenUsage usage = new TokenUsage();
}
