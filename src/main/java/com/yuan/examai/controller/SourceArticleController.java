package com.yuan.examai.controller;

import com.yuan.examai.common.PageResult;
import com.yuan.examai.common.Result;
import com.yuan.examai.dto.ArticleSaveRequest;
import com.yuan.examai.dto.ArticleVo;
import com.yuan.examai.dto.CreateGenerateTaskRequest;
import com.yuan.examai.dto.GenerateFromArticleRequest;
import com.yuan.examai.dto.GenerateTaskVo;
import com.yuan.examai.service.GenerateTaskService;
import com.yuan.examai.service.SourceArticleService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/ai/articles")
public class SourceArticleController {

    private final SourceArticleService sourceArticleService;
    private final GenerateTaskService generateTaskService;

    public SourceArticleController(SourceArticleService sourceArticleService,
                                   GenerateTaskService generateTaskService) {
        this.sourceArticleService = sourceArticleService;
        this.generateTaskService = generateTaskService;
    }

    @GetMapping
    public Result<PageResult<ArticleVo>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.success(sourceArticleService.list(keyword, page, size));
    }

    @GetMapping("/{id}")
    public Result<ArticleVo> detail(@PathVariable Long id) {
        return Result.success(sourceArticleService.get(id));
    }

    @PostMapping
    public Result<ArticleVo> create(@Valid @RequestBody ArticleSaveRequest request) {
        return Result.success(sourceArticleService.createFromText(request));
    }

    @PostMapping("/pdf")
    public Result<ArticleVo> createFromPdf(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "remark", required = false) String remark) {
        return Result.success(sourceArticleService.createFromPdf(file, title, remark));
    }

    @PutMapping("/{id}")
    public Result<ArticleVo> update(@PathVariable Long id, @Valid @RequestBody ArticleSaveRequest request) {
        return Result.success(sourceArticleService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        sourceArticleService.delete(id);
        return Result.success();
    }

    /** 从文章库创建异步出题任务（全覆盖分段） */
    @PostMapping("/{id}/generate")
    public Result<GenerateTaskVo> generate(@PathVariable Long id,
                                           @Valid @RequestBody GenerateFromArticleRequest request) {
        CreateGenerateTaskRequest taskReq = new CreateGenerateTaskRequest();
        taskReq.setArticleId(id);
        taskReq.setCount(request.getCount());
        taskReq.setTypes(request.getTypes());
        taskReq.setDefaultScore(request.getDefaultScore());
        taskReq.setTag(request.getTag());
        taskReq.setFullCoverage(true);
        return Result.success(generateTaskService.create(taskReq));
    }
}
