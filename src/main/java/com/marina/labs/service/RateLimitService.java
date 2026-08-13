package com.marina.labs.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class RateLimitService {

    @Value("${app.rate-limit.login.max-per-account:8}")
    private int loginMaxPerAccount;

    @Value("${app.rate-limit.login.max-per-ip:25}")
    private int loginMaxPerIp;

    @Value("${app.rate-limit.login.window-minutes:15}")
    private int loginWindowMinutes;

    @Value("${app.rate-limit.verify-email.max-per-account:8}")
    private int verifyEmailMax;

    @Value("${app.rate-limit.verify-email.window-minutes:15}")
    private int verifyEmailWindowMinutes;

    @Value("${app.rate-limit.register.max-per-ip:15}")
    private int registerMaxPerIp;

    @Value("${app.rate-limit.register.window-minutes:60}")
    private int registerWindowMinutes;

    @Value("${app.rate-limit.password-reset.max-per-ip:10}")
    private int passwordResetMaxPerIp;

    @Value("${app.rate-limit.password-reset.window-minutes:60}")
    private int passwordResetWindowMinutes;

    private Cache<String, Bucket> loginAccountBuckets;
    private Cache<String, Bucket> loginIpBuckets;
    private Cache<String, Bucket> verifyEmailBuckets;
    private Cache<String, Bucket> registerIpBuckets;
    private Cache<String, Bucket> passwordResetIpBuckets;

    @PostConstruct
    void init() {
        loginAccountBuckets = newCache(loginWindowMinutes);
        loginIpBuckets = newCache(loginWindowMinutes);
        verifyEmailBuckets = newCache(verifyEmailWindowMinutes);
        registerIpBuckets = newCache(registerWindowMinutes);
        passwordResetIpBuckets = newCache(passwordResetWindowMinutes);
    }

    public void checkLoginAllowed(String identifier, String ipAddress) {
        requireTokensAvailable(loginAccountBuckets, normalize(identifier), loginMaxPerAccount, loginWindowMinutes,
                "Too many failed login attempts for this account. Please try again in a few minutes.");
        requireTokensAvailable(loginIpBuckets, ipAddress, loginMaxPerIp, loginWindowMinutes,
                "Too many failed login attempts from your network. Please try again in a few minutes.");
    }

    public void recordLoginFailure(String identifier, String ipAddress) {
        consume(loginAccountBuckets, normalize(identifier), loginMaxPerAccount, loginWindowMinutes);
        consume(loginIpBuckets, ipAddress, loginMaxPerIp, loginWindowMinutes);
    }

    public void recordLoginSuccess(String identifier) {
        loginAccountBuckets.invalidate(normalize(identifier));
    }

    public void checkVerifyEmailAllowed(String email) {
        requireTokensAvailable(verifyEmailBuckets, normalize(email), verifyEmailMax, verifyEmailWindowMinutes,
                "Too many incorrect codes. Please request a new one and try again shortly.");
    }

    public void recordVerifyEmailFailure(String email, String ipAddress) {
        consume(verifyEmailBuckets, normalize(email), verifyEmailMax, verifyEmailWindowMinutes);
    }

    public void recordVerifyEmailSuccess(String email) {
        verifyEmailBuckets.invalidate(normalize(email));
    }

    public void checkRegisterAllowed(String ipAddress) {
        requireTokensAvailable(registerIpBuckets, ipAddress, registerMaxPerIp, registerWindowMinutes,
                "Too many signup attempts from your network. Please try again later.");
    }

    public void recordRegisterAttempt(String ipAddress) {
        consume(registerIpBuckets, ipAddress, registerMaxPerIp, registerWindowMinutes);
    }

    public void checkPasswordResetRequestAllowed(String ipAddress) {
        requireTokensAvailable(passwordResetIpBuckets, ipAddress, passwordResetMaxPerIp, passwordResetWindowMinutes,
                "Too many password reset requests from your network. Please try again later.");
    }

    public void recordPasswordResetRequest(String ipAddress) {
        consume(passwordResetIpBuckets, ipAddress, passwordResetMaxPerIp, passwordResetWindowMinutes);
    }

    private void requireTokensAvailable(Cache<String, Bucket> cache, String key, int maxAttempts, int windowMinutes,
                                         String lockedMessage) {
        Bucket bucket = cache.get(key, k -> newBucket(maxAttempts, windowMinutes));
        if (bucket.getAvailableTokens() <= 0) {
            log.warn("Rate limit lockout for key: {}", key);
            throw new IllegalStateException(lockedMessage);
        }
    }

    private void consume(Cache<String, Bucket> cache, String key, int maxAttempts, int windowMinutes) {
        Bucket bucket = cache.get(key, k -> newBucket(maxAttempts, windowMinutes));
        bucket.tryConsume(1);
    }

    private Bucket newBucket(int maxAttempts, int windowMinutes) {
        Bandwidth limit = Bandwidth.builder()
                .capacity(maxAttempts)
                .refillIntervally(maxAttempts, Duration.ofMinutes(windowMinutes))
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private Cache<String, Bucket> newCache(int windowMinutes) {
        return Caffeine.newBuilder()
                .expireAfterAccess(windowMinutes * 4L, TimeUnit.MINUTES)
                .maximumSize(100_000)
                .build();
    }

    private String normalize(String identifier) {
        return identifier == null ? "" : identifier.trim().toLowerCase();
    }
}
