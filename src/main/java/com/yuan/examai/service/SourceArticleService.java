package com.yuan.examai.service;

import com.yuan.examai.common.PageRequests;
import com.yuan.examai.common.PageResult;
import com.yuan.examai.config.AiProperties;
import com.yuan.examai.dto.ArticleSaveRequest;
import com.yuan.examai.dto.ArticleVo;
import com.yuan.examai.dto.GenerateFromArticleRequest;
import com.yuan.examai.dto.GenerateRequest;
import com.yuan.examai.dto.GenerateResponse;
import com.yuan.examai.entity.SourceArticle;
import com.yuan.examai.entity.SourceType;
import com.yuan.examai.repository.SourceArticleRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class SourceArticleService {

    private static final int PREVIEW_LEN = 160;

    private final SourceArticleRepository repository;
    private final PdfTextExtractor pdfTextExtractor;
    private final QuestionGenerateService questionGenerateService;
    private final AiProperties aiProperties;

    public SourceArticleService(SourceArticleRepository repository,
                                PdfTextExtractor pdfTextExtractor,
                                QuestionGenerateService questionGenerateService,
                                AiProperties aiProperties) {
        this.repository = repository;
        this.pdfTextExtractor = pdfTextExtractor;
        this.questionGenerateService = questionGenerateService;
        this.aiProperties = aiProperties;
    }

    @Transactional(readOnly = true)
    public PageResult<ArticleVo> list(String keyword, Integer page, Integer size) {
        Pageable pageable = PageRequests.of(page, size);
        Page<SourceArticle> articlePage = (keyword == null || keyword.isBlank())
                ? repository.findAllByOrderByUpdateTimeDesc(pageable)
                : repository.findByTitleContainingIgnoreCaseOrderByUpdateTimeDesc(keyword.trim(), pageable);
        return PageResult.of(
                articlePage.getContent().stream().map(a -> toVo(a, false)).toList(),
                articlePage.getTotalElements(),
                pageable.getPageNumber() + 1,
                pageable.getPageSize());
    }

    @Transactional(readOnly = true)
    public ArticleVo get(Long id) {
        return toVo(require(id), true);
    }

    @Transactional
    public ArticleVo createFromText(ArticleSaveRequest req) {
        SourceArticle article = new SourceArticle();
        article.setTitle(req.getTitle().trim());
        article.setSourceType(SourceType.TEXT);
        article.setContent(normalizeContent(req.getContent()));
        article.setCharCount(article.getContent().length());
        article.setRemark(blankToNull(req.getRemark()));
        return toVo(repository.save(article), true);
    }

    @Transactional
    public ArticleVo createFromPdf(MultipartFile file, String title, String remark) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请上传 PDF 文件");
        }
        if (file.getSize() > aiProperties.getMaxFileBytes()) {
            throw new IllegalArgumentException("文件大小不能超过 10MB");
        }
        String content = normalizeContent(pdfTextExtractor.extract(file));
        String resolvedTitle = (title == null || title.isBlank())
                ? defaultTitleFromFile(file.getOriginalFilename())
                : title.trim();
        SourceArticle article = new SourceArticle();
        article.setTitle(resolvedTitle);
        article.setSourceType(SourceType.PDF);
        article.setFileName(file.getOriginalFilename());
        article.setContent(content);
        article.setCharCount(content.length());
        article.setRemark(blankToNull(remark));
        return toVo(repository.save(article), true);
    }

    @Transactional
    public ArticleVo update(Long id, ArticleSaveRequest req) {
        SourceArticle article = require(id);
        article.setTitle(req.getTitle().trim());
        article.setContent(normalizeContent(req.getContent()));
        article.setCharCount(article.getContent().length());
        article.setRemark(blankToNull(req.getRemark()));
        return toVo(repository.save(article), true);
    }

    @Transactional
    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new IllegalArgumentException("文章不存在");
        }
        repository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public GenerateResponse generate(Long id, GenerateFromArticleRequest req) {
        SourceArticle article = require(id);
        GenerateRequest generateRequest = new GenerateRequest();
        generateRequest.setArticle(article.getContent());
        generateRequest.setCount(req.getCount());
        generateRequest.setTypes(req.getTypes());
        generateRequest.setDefaultScore(req.getDefaultScore());
        String tag = req.getTag();
        if (tag == null || tag.isBlank()) {
            tag = article.getTitle();
        }
        generateRequest.setTag(tag);
        return questionGenerateService.generate(generateRequest);
    }

    private SourceArticle require(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("文章不存在"));
    }

    private String normalizeContent(String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("文章内容不能为空");
        }
        return content.trim().replace("\u0000", "");
    }

    private String defaultTitleFromFile(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "未命名 PDF";
        }
        String name = fileName;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        if (name.toLowerCase().endsWith(".pdf")) {
            name = name.substring(0, name.length() - 4);
        }
        return name.isBlank() ? "未命名 PDF" : name;
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private ArticleVo toVo(SourceArticle a, boolean withContent) {
        ArticleVo vo = new ArticleVo();
        vo.setId(a.getId());
        vo.setTitle(a.getTitle());
        vo.setSourceType(a.getSourceType());
        vo.setFileName(a.getFileName());
        vo.setCharCount(a.getCharCount());
        vo.setRemark(a.getRemark());
        vo.setCreateTime(a.getCreateTime());
        vo.setUpdateTime(a.getUpdateTime());
        String content = a.getContent() == null ? "" : a.getContent();
        if (withContent) {
            vo.setContent(content);
        }
        if (content.length() <= PREVIEW_LEN) {
            vo.setPreview(content);
        } else {
            vo.setPreview(content.substring(0, PREVIEW_LEN) + "…");
        }
        return vo;
    }
}
