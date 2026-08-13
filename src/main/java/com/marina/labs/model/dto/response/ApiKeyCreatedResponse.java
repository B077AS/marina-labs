package com.marina.labs.model.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiKeyCreatedResponse {
    private String keyType;
    private String keyName;
    private String apiKey;
    private String keyPrefix;
    private java.time.LocalDateTime createdAt;
    private String warning;
}