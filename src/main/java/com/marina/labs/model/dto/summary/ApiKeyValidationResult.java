package com.marina.labs.model.dto.summary;

import com.marina.labs.model.entity.ApiKey;
import com.marina.labs.model.entity.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Result of API key validation containing user and key information
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiKeyValidationResult {
    private boolean valid;
    private User user;
    private ApiKey apiKey;
    private String errorMessage;

    public static ApiKeyValidationResult invalid(String errorMessage) {
        return ApiKeyValidationResult.builder()
                .valid(false)
                .errorMessage(errorMessage)
                .build();
    }

    public static ApiKeyValidationResult valid(User user, ApiKey apiKey) {
        return ApiKeyValidationResult.builder()
                .valid(true)
                .user(user)
                .apiKey(apiKey)
                .build();
    }
}