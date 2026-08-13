package com.marina.labs.model.dto.response;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ValidationAnonymousResponse {
    private String filename;
    private String documentType;
    private String documentProfile;
    private String result;
    private Integer errorCount;
    private Integer warningCount;
    private Integer processingTimeMs;
}