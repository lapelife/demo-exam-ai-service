package com.yuan.examai;

import com.yuan.examai.config.AiProperties;
import com.yuan.examai.config.H2DataDirInitializer;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(AiProperties.class)
public class ExamAiApplication {

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(ExamAiApplication.class);
        // 固定 H2 绝对路径，避免工作目录变化导致文章库「消失」
        app.addInitializers(new H2DataDirInitializer());
        app.run(args);
    }
}
