package com.marina.labs.service;

import com.marina.labs.model.entity.BetaKey;
import com.marina.labs.model.entity.User;
import com.marina.labs.model.dto.summary.BetaKeySummary;
import com.marina.labs.repository.BetaKeyRepository;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class BetaKeyService {

    private static final char[] KEY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final int MAX_KEYS_PER_BATCH = 100;

    private final BetaKeyRepository betaKeyRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    @Getter
    @Value("${marina.beta.enabled:false}")
    private boolean betaEnabled;

    @Transactional
    public List<BetaKeySummary> generateKeys(int count) {
        if (count < 1 || count > MAX_KEYS_PER_BATCH) {
            throw new IllegalArgumentException("Count must be between 1 and " + MAX_KEYS_PER_BATCH);
        }
        List<BetaKey> keys = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            keys.add(BetaKey.builder().keyValue(randomKey()).build());
        }
        betaKeyRepository.saveAll(keys);
        log.info("Generated {} beta key(s)", count);
        return keys.stream().map(this::toSummary).toList();
    }

    @Transactional(readOnly = true)
    public List<BetaKeySummary> listKeys() {
        return betaKeyRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toSummary)
                .toList();
    }

    @Transactional
    public void deleteKey(UUID betaKeyId) {
        BetaKey key = betaKeyRepository.findById(betaKeyId)
                .orElseThrow(() -> new IllegalArgumentException("Beta key not found"));
        if (key.isUsed()) {
            throw new IllegalStateException("Cannot delete a beta key that has already been used");
        }
        betaKeyRepository.delete(key);
    }

    @Transactional
    public BetaKey validate(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new IllegalStateException("A beta key is required to register during the closed beta");
        }
        BetaKey key = betaKeyRepository.findByKeyValue(rawKey.trim().toUpperCase())
                .orElseThrow(() -> new IllegalStateException("Invalid beta key"));
        if (key.isUsed()) {
            throw new IllegalStateException("This beta key has already been used");
        }
        return key;
    }

    @Transactional
    public void consume(BetaKey key, User user) {
        key.setUsedBy(user);
        key.setUsedAt(LocalDateTime.now());
        betaKeyRepository.save(key);
        log.info("Beta key {} consumed by user {}", key.getKeyValue(), user.getEmail());
    }

    private String randomKey() {
        StringBuilder sb = new StringBuilder("MRNA");
        for (int group = 0; group < 3; group++) {
            sb.append('-');
            for (int i = 0; i < 4; i++) {
                sb.append(KEY_ALPHABET[secureRandom.nextInt(KEY_ALPHABET.length)]);
            }
        }
        return sb.toString();
    }

    private BetaKeySummary toSummary(BetaKey key) {
        return BetaKeySummary.builder()
                .id(key.getId())
                .keyValue(key.getKeyValue())
                .used(key.isUsed())
                .usedByUsername(key.getUsedBy() != null ? key.getUsedBy().getUsername() : null)
                .usedAt(key.getUsedAt())
                .createdAt(key.getCreatedAt())
                .build();
    }
}
