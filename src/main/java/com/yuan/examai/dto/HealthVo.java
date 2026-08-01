package com.yuan.examai.dto;

import lombok.Data;

@Data
public class HealthVo {

    private String status;

    private boolean apiKeyConfigured;

    private String model;

    private String baseUrl;

    private boolean serviceTokenRequired;
}
