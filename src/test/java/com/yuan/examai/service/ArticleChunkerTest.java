package com.yuan.examai.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArticleChunkerTest {

    private final ArticleChunker chunker = new ArticleChunker();

    @Test
    void splitLongTextIntoMultipleChunks() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            sb.append("段落").append(i).append("：这是一段用于测试切分的中文内容。\n\n");
        }
        List<String> chunks = chunker.split(sb.toString(), 200, 20);
        assertTrue(chunks.size() > 1);
        int total = chunks.stream().mapToInt(String::length).sum();
        assertTrue(total >= sb.toString().trim().length());
    }

    @Test
    void pickEvenlyCoversEnds() {
        List<String> chunks = List.of("A", "B", "C", "D", "E", "F", "G", "H");
        List<String> picked = chunker.pickEvenly(chunks, 3);
        assertEquals(3, picked.size());
        assertEquals("A", picked.get(0));
        assertEquals("H", picked.get(2));
    }

    @Test
    void allocateCountsSumEqualsTotal() {
        List<String> chunks = List.of("aaaa", "bb", "cccccccc");
        int[] alloc = chunker.allocateCounts(chunks, 10);
        int sum = 0;
        for (int a : alloc) {
            sum += a;
            assertTrue(a >= 1);
        }
        assertEquals(10, sum);
    }
}
