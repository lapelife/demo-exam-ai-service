package com.yuan.examai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yuan.examai.config.AiProperties;
import com.yuan.examai.dto.GenerateRequest;
import com.yuan.examai.dto.GenerateResponse;
import com.yuan.examai.dto.GeneratedQuestionDto;
import com.yuan.examai.dto.QuestionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class QuestionGenerateServiceTest {

    private QuestionGenerateService service;

    @BeforeEach
    void setUp() {
        AiProperties props = new AiProperties();
        props.setApiKey("");
        props.setMaxArticleChars(20000);
        service = new QuestionGenerateService(props, mock(ZhipuClient.class), new ObjectMapper(), new ArticleChunker());
    }

    @Test
    void mockGenerateReturnsValidStructure() {
        GenerateRequest req = new GenerateRequest();
        req.setArticle("光合作用是绿色植物利用光能将二氧化碳和水转化为有机物并释放氧气的过程。");
        req.setCount(3);
        req.setTypes(List.of(QuestionType.SINGLE, QuestionType.MULTI, QuestionType.JUDGE));
        req.setDefaultScore(5);
        req.setTag("生物");

        GenerateResponse res = service.generate(req);
        assertTrue(res.isMock());
        assertEquals(3, res.getQuestions().size());
        for (GeneratedQuestionDto q : res.getQuestions()) {
            assertEquals(5, q.getScore());
            assertEquals("生物", q.getTag());
            assertFalse(q.getContent().isBlank());
            assertTrue(q.getOptions().contains("\"key\""));
            assertFalse(q.getAnswer().isBlank());
        }
    }

    @Test
    void parseAndValidateQuestions() {
        String json = "["
                + "{\"type\":\"SINGLE\",\"content\":\"题干1\","
                + "\"options\":[{\"key\":\"A\",\"text\":\"选项A\"},{\"key\":\"B\",\"text\":\"选项B\"}],"
                + "\"answer\":\"A\"},"
                + "{\"type\":\"MULTI\",\"content\":\"题干2\","
                + "\"options\":[{\"key\":\"A\",\"text\":\"1\"},{\"key\":\"B\",\"text\":\"2\"},{\"key\":\"C\",\"text\":\"3\"}],"
                + "\"answer\":\"A,C\"}"
                + "]";
        List<GeneratedQuestionDto> parsed = service.parseQuestions(json);
        List<GeneratedQuestionDto> validated = service.normalizeAndValidate(
                parsed, EnumSet.allOf(QuestionType.class), 10, "AI生成", 5);
        assertEquals(2, validated.size());
        assertEquals("A", validated.get(0).getAnswer());
        assertEquals("A,C", validated.get(1).getAnswer());
    }

    @Test
    void truncateLongArticle() {
        AiProperties props = new AiProperties();
        props.setApiKey("");
        props.setMaxArticleChars(10);
        QuestionGenerateService shortService =
                new QuestionGenerateService(props, mock(ZhipuClient.class), new ObjectMapper(), new ArticleChunker());
        String normalized = shortService.normalizeArticle("0123456789ABCDEF");
        assertEquals(10, normalized.length());
    }
}
