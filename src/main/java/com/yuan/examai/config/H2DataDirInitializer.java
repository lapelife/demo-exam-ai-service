package com.yuan.examai.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

/**
 * 将 H2 固定到绝对目录，避免因启动工作目录变化导致「文章库数据消失」。
 */
public class H2DataDirInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final Logger log = LoggerFactory.getLogger(H2DataDirInitializer.class);

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        String configured = System.getenv("AI_DATA_DIR");
        if (configured == null || configured.isBlank()) {
            configured = System.getProperty("AI_DATA_DIR");
        }
        Path dataDir = (configured == null || configured.isBlank())
                ? Paths.get(System.getProperty("user.home"), ".demo-exam-ai", "data")
                : Paths.get(configured);

        try {
            Files.createDirectories(dataDir);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建 AI 数据目录: " + dataDir, e);
        }

        migrateLegacyIfNeeded(dataDir);

        Path dbFile = dataDir.resolve("ai-articles");
        // 勿加 DATABASE_TO_UPPER=FALSE：旧库表名为 SOURCE_ARTICLE，关闭后 Hibernate 会按小写查不到表
        String url = "jdbc:h2:file:" + dbFile.toAbsolutePath().toString().replace('\\', '/')
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1;AUTO_RECONNECT=TRUE";

        Map<String, Object> props = new HashMap<>();
        props.put("spring.datasource.url", url);
        props.put("ai.resolved-data-dir", dataDir.toAbsolutePath().toString());
        context.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("h2DataDirOverrides", props));

        log.info("文章库 H2 数据目录（绝对路径）: {}", dataDir.toAbsolutePath());
        log.info("文章库 JDBC URL: {}", url);
    }

    /** 若新目录尚无库文件，而项目下 ./data 有旧库，则复制过去 */
    private void migrateLegacyIfNeeded(Path dataDir) {
        Path targetMv = dataDir.resolve("ai-articles.mv.db");
        if (Files.exists(targetMv)) {
            return;
        }
        Path[] candidates = new Path[] {
                Paths.get("data", "ai-articles.mv.db"),
                Paths.get("demo-exam-ai-service", "data", "ai-articles.mv.db"),
        };
        for (Path legacy : candidates) {
            if (!Files.exists(legacy)) {
                continue;
            }
            try {
                Files.copy(legacy, targetMv, StandardCopyOption.COPY_ATTRIBUTES);
                Path legacyTrace = legacy.resolveSibling("ai-articles.trace.db");
                if (Files.exists(legacyTrace)) {
                    Files.copy(legacyTrace, dataDir.resolve("ai-articles.trace.db"),
                            StandardCopyOption.COPY_ATTRIBUTES);
                }
                log.info("已迁移旧文章库文件: {} -> {}", legacy.toAbsolutePath(), targetMv.toAbsolutePath());
                return;
            } catch (IOException e) {
                log.warn("迁移旧文章库失败: {}", e.getMessage());
            }
        }
    }
}
