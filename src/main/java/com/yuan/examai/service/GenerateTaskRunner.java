package com.yuan.examai.service;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
public class GenerateTaskRunner {

    private final GenerateTaskService generateTaskService;

    public GenerateTaskRunner(GenerateTaskService generateTaskService) {
        this.generateTaskService = generateTaskService;
    }

    @Async("generateTaskExecutor")
    public void run(Long taskId, String content) {
        generateTaskService.execute(taskId, content);
    }
}
