package com.marina.labs.service;

import com.marina.labs.model.entity.ApiKey;
import com.marina.labs.model.entity.User;
import com.marina.labs.model.dto.summary.ApiKeyValidationResult;
import com.marina.labs.repository.ApiKeyRepository;
import com.marina.labs.security.RsaKeyPairLoader;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.*;
import jakarta.annotation.PostConstruct;
import org.springframework.transaction.annotation.Transactional;

import java.security.*;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApiKeyService {

    private final ApiKeyRepository apiKeyRepository;

    @Value("${jwt.issuer:marina-labs}")
    private String issuer;

    @Value("${jwt.keys.directory:keys}")
    private String jwtKeysDirectory;

    @Value("${api-keys.directory:}")
    private String apiKeysDirectoryConfig;

    @Value("${api-keys.private-key-file:api_keys_private.pem}")
    private String privateKeyFileName;

    @Value("${api-keys.public-key-file:api_keys_public.pem}")
    private String publicKeyFileName;

    @Value("${app.limits.max-service-keys}")
    private int maxServiceKeys;

    private static final String SERVICE_KEY_PREFIX = "ml_svc_";
    private static final String SERVICE_AUDIENCE = "service-api";

    private PrivateKey privateKey;
    private PublicKey publicKey;

    @PostConstruct
    public void init() {
        try {
            String apiKeysDir = apiKeysDirectoryConfig.isEmpty()
                    ? jwtKeysDirectory + "/api-keys"
                    : apiKeysDirectoryConfig;

            KeyPair keyPair = loadOrGenerateKeyPair(apiKeysDir);
            this.privateKey = keyPair.getPrivate();
            this.publicKey = keyPair.getPublic();

            log.info("API key signing keys initialized from {}", apiKeysDir);
        } catch (Exception e) {
            log.error("Failed to initialize API key signing keys", e);
            throw new RuntimeException("Failed to initialize API key signing keys", e);
        }
    }

    public ApiKey createServiceKey(User user, String keyName) {

        if (user.getRole() != User.Role.SUPER_ADMIN) {
            long existingCount = apiKeyRepository.countByUserAndIsActive(user, true);

            if (existingCount >= maxServiceKeys) {
                throw new IllegalStateException(
                        String.format("Maximum number of service keys (%d) reached. Please revoke an existing key first.",
                                maxServiceKeys));
            }
        }

        return createApiKey(user, keyName);
    }

    private ApiKey createApiKey(User user, String keyName) {
        String keyId = UUID.randomUUID().toString();

        String uniqueId = generateShortUniqueId();
        String jwtToken = createApiKeyJwt(user, keyId);
        String fullApiKey = SERVICE_KEY_PREFIX + uniqueId + "_" + jwtToken;

        ApiKey apiKey = ApiKey.builder()
                .user(user)
                .keyName(keyName)
                .keyId(keyId)
                .plainTextKey(fullApiKey)
                .keyPrefix(fullApiKey.substring(0, 15))
                .isActive(true)
                .build();

        log.info("Created service API key for user: {}", user.getEmail());
        return apiKeyRepository.save(apiKey);
    }

    private String generateShortUniqueId() {
        String uuid = UUID.randomUUID().toString().replace("-", "");
        return uuid.substring(0, 8);
    }

    @Transactional(readOnly = true)
    public ApiKeyValidationResult validateApiKey(String apiKey) {
        if (apiKey == null) {
            return ApiKeyValidationResult.invalid("API key is required");
        }

        if (!apiKey.startsWith(SERVICE_KEY_PREFIX)) {
            log.warn("API key has invalid prefix");
            return ApiKeyValidationResult.invalid("Invalid API key format");
        }

        String withoutPrefix = apiKey.substring(SERVICE_KEY_PREFIX.length());

        int underscoreIndex = withoutPrefix.indexOf('_');
        if (underscoreIndex == -1) {
            log.warn("API key has invalid format - missing separator");
            return ApiKeyValidationResult.invalid("Invalid API key format");
        }

        String jwtToken = withoutPrefix.substring(underscoreIndex + 1);

        try {
            Claims claims = parseAndVerifyJwt(jwtToken);

            String audience = claims.getAudience().iterator().next();
            if (!SERVICE_AUDIENCE.equals(audience)) {
                log.warn("JWT has wrong audience: {}", audience);
                return ApiKeyValidationResult.invalid("Invalid key type");
            }

            String keyId = claims.get("keyId", String.class);
            ApiKey storedKey = apiKeyRepository.findByKeyId(keyId).orElse(null);

            if (storedKey == null) {
                log.warn("API key not found: {}", keyId);
                return ApiKeyValidationResult.invalid("Invalid API key");
            }

            if (!storedKey.isValid()) {
                log.warn("Invalid or revoked API key used: {}", keyId);
                return ApiKeyValidationResult.invalid("API key has been revoked");
            }

            User user = storedKey.getUser();
            user.getEmail();

            updateLastUsedAsync(storedKey.getId());

            log.debug("API key validated: {}", keyId);
            return ApiKeyValidationResult.valid(user, storedKey);

        } catch (ExpiredJwtException e) {
            return ApiKeyValidationResult.invalid("API key has expired");
        } catch (JwtException e) {
            log.warn("Invalid JWT: {}", e.getMessage());
            return ApiKeyValidationResult.invalid("Invalid API key signature");
        }
    }

    public void revokeApiKey(User user, UUID keyId) {
        ApiKey key = apiKeyRepository.findById(keyId)
                .orElseThrow(() -> new IllegalArgumentException("API key not found"));

        if (!key.getUser().getId().equals(user.getId())) {
            throw new SecurityException("Cannot revoke another user's API key");
        }

        key.revoke();
        apiKeyRepository.save(key);
        log.info("Revoked API key for user: {}", user.getEmail());
    }

    @org.springframework.scheduling.annotation.Async
    public void updateLastUsedAsync(UUID apiKeyId) {
        apiKeyRepository.findById(apiKeyId).ifPresent(key -> {
            key.updateLastUsed();
            apiKeyRepository.save(key);
        });
    }

    private String createApiKeyJwt(User user, String keyId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("keyId", keyId);
        claims.put("userId", user.getId().toString());
        claims.put("email", user.getEmail());

        Date now = new Date();

        JwtBuilder builder = Jwts.builder()
                .claims(claims)
                .subject("api-key")
                .issuer(issuer + "-api-keys")
                .audience().add(SERVICE_AUDIENCE).and()
                .issuedAt(now)
                .signWith(privateKey, Jwts.SIG.RS256);

        return builder.compact();
    }

    private Claims parseAndVerifyJwt(String token) {
        return Jwts.parser()
                .verifyWith(publicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private KeyPair loadOrGenerateKeyPair(String keysDirectory) throws Exception {
        return RsaKeyPairLoader.loadOrGenerate(keysDirectory, privateKeyFileName, publicKeyFileName);
    }
}