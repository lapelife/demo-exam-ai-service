package com.yuan.examai.controller;

import com.yuan.examai.common.PageResult;
import com.yuan.examai.common.Result;
import com.yuan.examai.dto.CreateGenerateTaskRequest;
import com.yuan.examai.dto.GenerateTaskVo;
import com.yuan.examai.dto.QuestionType;
import com.yuan.examai.service.GenerateTaskService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
@RequestMapping("/api/ai/tasks")
public class GenerateTaskController {

    private final GenerateTaskService generateTaskService;

    public GenerateTaskController(GenerateTaskService generateTaskService) {
        this.generateTaskService = generateTaskService;
    }

    @GetMapping
    public Result<PageResult<GenerateTaskVo>> list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.success(generateTaskService.list(page, size));
    }

    @GetMapping("/{id}")
    public Result<GenerateTaskVo> detail(@PathVariable Long id) {
        return Result.success(generateTaskService.get(id));
    }

    @PostMapping
    public Result<GenerateTaskVo> create(@Valid @RequestBody CreateGenerateTaskRequest request) {
        return Result.success(generateTaskService.create(request));
    }

    @PostMapping("/pdf")
    public Result<GenerateTaskVo> createFromPdf(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "count", required = false, defaultValue = "5") Integer count,
            @RequestParam(value = "types", required = false) String types,
            @RequestParam(value = "defaultScore", required = false, defaultValue = "10") Integer defaultScore,
            @RequestParam(value = "tag", required = false, defaultValue = "AI生成") String tag,
            @RequestParam(value = "fullCoverage", required = false, defaultValue = "true") Boolean fullCoverage) {
        CreateGenerateTaskRequest req = new CreateGenerateTaskRequest();
        req.setCount(count);
        req.setTypes(parseTypes(types));
        req.setDefaultScore(defaultScore);
        req.setTag(tag);
        req.setFullCoverage(fullCoverage);
        return Result.success(generateTaskService.createFromPdf(file, req));
    }

    private List<QuestionType> parseTypes(String types) {
        if (types == null || types.isBlank()) {
            return null;
        }
        List<QuestionType> list = new ArrayList<>();
        for (String part : types.split(",")) {
            String t = part.trim();
            if (!t.isEmpty()) {
                list.add(QuestionType.valueOf(t.toUpperCase()));
            }
        }
        return list.isEmpty() ? null : list;
    }
}
