package com.yuan.examai.service;

import com.yuan.examai.dto.GeneratedQuestionDto;
import com.yuan.examai.dto.QuestionType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestionDeduplicatorTest {

    @Test
    void normalizeIgnoresWhitespaceAndPunctuation() {
        String a = QuestionDeduplicator.normalizeStem("什么是  Java？");
        String b = QuestionDeduplicator.normalizeStem("什么是Java");
        assertEquals(a, b);
    }

    @Test
    void exactAndNearDuplicatesDetected() {
        assertTrue(QuestionDeduplicator.isNearDuplicate(
                "Java 是一种面向对象的编程语言",
                "Java是一种面向对象的编程语言。"));
        assertTrue(QuestionDeduplicator.isNearDuplicate(
                "光合作用是绿色植物利用光能制造有机物的过程",
                "光合作用是绿色植物利用光能制造有机物的过程吗"));
        assertFalse(QuestionDeduplicator.isNearDuplicate(
                "Java 的基本数据类型有哪些",
                "HTTP 状态码 404 表示什么"));
    }

    @Test
    void tryAddSkipsDuplicates() {
        List<GeneratedQuestionDto> bucket = new ArrayList<>();
        Set<String> fps = new HashSet<>();
        GeneratedQuestionDto q1 = q(QuestionType.SINGLE, "JVM 是什么？");
        GeneratedQuestionDto q2 = q(QuestionType.SINGLE, "JVM是什么");
        GeneratedQuestionDto q3 = q(QuestionType.JUDGE, "JVM 是什么？");
        assertTrue(QuestionDeduplicator.tryAdd(q1, fps, bucket));
        assertFalse(QuestionDeduplicator.tryAdd(q2, fps, bucket));
        assertTrue(QuestionDeduplicator.tryAdd(q3, fps, bucket));
        assertEquals(2, bucket.size());
    }

    private static GeneratedQuestionDto q(QuestionType type, String content) {
        GeneratedQuestionDto dto = new GeneratedQuestionDto();
        dto.setType(type);
        dto.setContent(content);
        return dto;
    }
}
