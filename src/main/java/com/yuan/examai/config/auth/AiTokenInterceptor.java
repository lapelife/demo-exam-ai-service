package com.yuan.examai.config.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yuan.examai.common.Result;
import com.yuan.examai.config.AiProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class AiTokenInterceptor implements HandlerInterceptor {

    public static final String HEADER = "X-AI-Token";

    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;

    public AiTokenInterceptor(AiProperties aiProperties, ObjectMapper objectMapper) {
        this.aiProperties = aiProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (!aiProperties.hasServiceToken()) {
            return true;
        }
        String token = request.getHeader(HEADER);
        if (token != null && token.equals(aiProperties.getServiceToken())) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), Result.error(401, "无效或缺失 X-AI-Token"));
        return false;
    }
}
