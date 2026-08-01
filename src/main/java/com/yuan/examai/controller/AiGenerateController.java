package com.yuan.examai.controller;

import com.yuan.examai.common.Result;
import com.yuan.examai.config.AiProperties;
import com.yuan.examai.dto.GenerateRequest;
import com.yuan.examai.dto.GenerateResponse;
import com.yuan.examai.dto.HealthVo;
import com.yuan.examai.dto.QuestionType;
import com.yuan.examai.service.PdfTextExtractor;
import com.yuan.examai.service.QuestionGenerateService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/ai")
public class AiGenerateController {

    private final QuestionGenerateService questionGenerateService;
    private final PdfTextExtractor pdfTextExtractor;
    private final AiProperties aiProperties;

    public AiGenerateController(QuestionGenerateService questionGenerateService,
                                PdfTextExtractor pdfTextExtractor,
                                AiProperties aiProperties) {
        this.questionGenerateService = questionGenerateService;
        this.pdfTextExtractor = pdfTextExtractor;
        this.aiProperties = aiProperties;
    }

    @GetMapping("/health")
    public Result<HealthVo> health() {
        HealthVo vo = new HealthVo();
        vo.setStatus("UP");
        vo.setApiKeyConfigured(aiProperties.hasApiKey());
        vo.setModel(aiProperties.getModel());
        vo.setBaseUrl(aiProperties.getBaseUrl());
        vo.setServiceTokenRequired(aiProperties.hasServiceToken());
        return Result.success(vo);
    }

    @PostMapping("/generate")
    public Result<GenerateResponse> generate(@Valid @RequestBody GenerateRequest request) {
        return Result.success(questionGenerateService.generate(request));
    }

    @PostMapping("/generate/pdf")
    public Result<GenerateResponse> generateFromPdf(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "count", required = false, defaultValue = "5") Integer count,
            @RequestParam(value = "types", required = false) String types,
            @RequestParam(value = "defaultScore", required = false, defaultValue = "10") Integer defaultScore,
            @RequestParam(value = "tag", required = false, defaultValue = "AI生成") String tag) {
        if (file.getSize() > aiProperties.getMaxFileBytes()) {
            throw new IllegalArgumentException("文件大小不能超过 10MB");
        }
        String article = pdfTextExtractor.extract(file);
        GenerateRequest request = new GenerateRequest();
        request.setArticle(article);
        request.setCount(count);
        request.setDefaultScore(defaultScore);
        request.setTag(tag);
        request.setTypes(parseTypes(types));
        return Result.success(questionGenerateService.generate(request));
    }

    private List<QuestionType> parseTypes(String types) {
        if (types == null || types.isBlank()) {
            return null;
        }
        List<QuestionType> list = new ArrayList<>();
        for (String part : types.split(",")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            list.add(QuestionType.valueOf(t.toUpperCase()));
        }
        return list.isEmpty() ? null : list;
    }
}
