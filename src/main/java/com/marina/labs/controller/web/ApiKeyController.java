package com.marina.labs.controller.web;

import com.marina.labs.model.entity.ApiKey;
import com.marina.labs.model.entity.User;
import com.marina.labs.model.dto.response.ErrorResponse;
import com.marina.labs.model.dto.response.ApiKeyCreatedResponse;
import com.marina.labs.model.dto.summary.ApiKeySummary;
import com.marina.labs.model.dto.request.CreateKeyRequest;
import com.marina.labs.security.CustomUserDetails;
import com.marina.labs.security.SecurityUtil;
import com.marina.labs.service.ApiKeyService;
import com.marina.labs.repository.ApiKeyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/keys")
public class ApiKeyController {

    private final ApiKeyService apiKeyService;
    private final ApiKeyRepository apiKeyRepository;
    private final SecurityUtil securityUtil;

    @GetMapping
    public ResponseEntity<?> listKeys(@AuthenticationPrincipal CustomUserDetails principal) {
        try {
            User user = securityUtil.getCurrentUser(principal);
            List<ApiKey> keys = apiKeyRepository.findByUserOrderByCreatedAtDesc(user);

            List<ApiKeySummary> response = keys.stream()
                    .map(ApiKeySummary::from)
                    .collect(Collectors.toList());

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("Error listing API keys", e);
            return ErrorResponse.of(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to list API keys");
        }
    }

    @PostMapping("/service")
    public ResponseEntity<?> createServiceKey(@RequestBody CreateKeyRequest request,
                                               @AuthenticationPrincipal CustomUserDetails principal) {
        try {
            User user = securityUtil.getCurrentUser(principal);
            ApiKey apiKey = apiKeyService.createServiceKey(user, request.getKeyName());

            ApiKeyCreatedResponse response = ApiKeyCreatedResponse.builder()
                    .keyType("SERVICE")
                    .keyName(apiKey.getKeyName())
                    .apiKey(apiKey.getPlainTextKey())
                    .keyPrefix(apiKey.getKeyPrefix())
                    .createdAt(apiKey.getCreatedAt())
                    .warning("Store this key securely. It will not be shown again.")
                    .build();

            return ResponseEntity.status(HttpStatus.CREATED).body(response);

        } catch (IllegalStateException e) {
            log.warn("Failed to create service key: {}", e.getMessage());
            return ErrorResponse.of(HttpStatus.BAD_REQUEST, e.getMessage());

        } catch (Exception e) {
            log.error("Error creating service API key", e);
            return ErrorResponse.of(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to create API key");
        }
    }

    @DeleteMapping("/{keyId}")
    public ResponseEntity<?> revokeKey(@PathVariable UUID keyId,
                                        @AuthenticationPrincipal CustomUserDetails principal) {
        try {
            User user = securityUtil.getCurrentUser(principal);
            apiKeyService.revokeApiKey(user, keyId);

            return ResponseEntity.ok(Map.of("message", "API key revoked successfully"));

        } catch (IllegalArgumentException e) {
            return ErrorResponse.of(HttpStatus.NOT_FOUND, e.getMessage());

        } catch (SecurityException e) {
            return ErrorResponse.of(HttpStatus.FORBIDDEN, e.getMessage());

        } catch (Exception e) {
            log.error("Error revoking API key", e);
            return ErrorResponse.of(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to revoke API key");
        }
    }
}