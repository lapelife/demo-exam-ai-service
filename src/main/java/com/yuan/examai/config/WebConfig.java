package com.yuan.examai.config;

import com.yuan.examai.config.auth.AiTokenInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AiTokenInterceptor aiTokenInterceptor;

    public WebConfig(AiTokenInterceptor aiTokenInterceptor) {
        this.aiTokenInterceptor = aiTokenInterceptor;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(false);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(aiTokenInterceptor)
                .addPathPatterns("/api/ai/**")
                .excludePathPatterns("/api/ai/health");
    }
}
