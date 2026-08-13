package com.marina.labs.model.dto.summary;

import com.marina.labs.model.entity.ApiKey;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@Builder
public class ApiKeySummary {
    private UUID id;
    private String keyType;
    private String keyName;
    private String keyPrefix;
    private LocalDateTime createdAt;
    private LocalDateTime lastUsedAt;
    private Boolean isActive;

    public static ApiKeySummary from(ApiKey key) {
        return ApiKeySummary.builder()
                .id(key.getId())
                .keyType("SERVICE")
                .keyName(key.getKeyName())
                .keyPrefix(key.getKeyPrefix())
                .createdAt(key.getCreatedAt())
                .lastUsedAt(key.getLastUsedAt())
                .isActive(key.getIsActive())
                .build();
    }
}