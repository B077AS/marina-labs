package com.marina.labs.service;

import com.marina.labs.model.entity.BetaKey;
import com.marina.labs.model.entity.EmailVerificationToken;
import com.marina.labs.model.entity.PasswordResetToken;
import com.marina.labs.model.entity.UsageStats;
import com.marina.labs.model.entity.User;
import com.marina.labs.model.dto.response.AuthResponse;
import com.marina.labs.model.dto.request.RegisterRequest;
import com.marina.labs.repository.EmailVerificationTokenRepository;
import com.marina.labs.repository.PasswordResetTokenRepository;
import com.marina.labs.repository.UserRepository;
import com.marina.labs.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int VERIFICATION_EXPIRY_MINUTES = 15;
    private static final long RESEND_COOLDOWN_SECONDS = 60;

    private static final int PASSWORD_RESET_EXPIRY_MINUTES = 30;
    private static final long PASSWORD_RESET_COOLDOWN_SECONDS = 60;

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository tokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final EmailService emailService;
    private final PasswordEncoder passwordEncoder;
    private final BetaKeyService betaKeyService;
    private final RateLimitService rateLimitService;
    private final AuthTokenService authTokenService;
    private final SessionRegistry sessionRegistry;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${app.limits.validations}")
    private int validationsLimit;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        var existing = userRepository.findByEmail(request.getEmail());
        if (existing.isPresent()) {
            User existingUser = existing.get();
            if (existingUser.isEmailVerified()) {
                throw new IllegalArgumentException("Email already registered");
            }
            issueVerificationCode(existingUser);
            log.info("Resent verification code for pending registration: {}", existingUser.getEmail());
            return buildAuthResponse(existingUser);
        }

        if (userRepository.existsByUsername(request.getUsername())) {
            throw new IllegalArgumentException("Username already taken");
        }

        BetaKey betaKey = betaKeyService.isBetaEnabled()
                ? betaKeyService.validate(request.getBetaKey())
                : null;

        User user = User.builder()
                .email(request.getEmail())
                .username(request.getUsername())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .role(User.Role.USER)
                .emailVerified(false)
                .build();

        user = userRepository.save(user);

        if (betaKey != null) {
            betaKeyService.consume(betaKey, user);
        }

        log.info("User registered successfully: {} ({})", user.getEmail(), user.getRole());

        issueVerificationCode(user);

        return buildAuthResponse(user);
    }

    private void issueVerificationCode(User user) {
        String code = String.format("%06d", secureRandom.nextInt(1_000_000));
        LocalDateTime now = LocalDateTime.now();

        tokenRepository.findByUser(user).ifPresentOrElse(token -> {
            token.setCode(code);
            token.setExpiresAt(now.plusMinutes(VERIFICATION_EXPIRY_MINUTES));
            token.setLastResentAt(now);
            tokenRepository.save(token);
        }, () -> tokenRepository.save(EmailVerificationToken.builder()
                .user(user)
                .code(code)
                .expiresAt(now.plusMinutes(VERIFICATION_EXPIRY_MINUTES))
                .lastResentAt(now)
                .build()));

        emailService.sendVerificationEmail(user.getEmail(), code);
    }

    @Transactional
    public User verifyEmail(String email, String code, String ipAddress) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("No account found with that email"));

        if (user.isEmailVerified()) {
            throw new IllegalStateException("Email is already verified");
        }

        EmailVerificationToken token = tokenRepository.findByUser(user)
                .orElseThrow(() -> new IllegalStateException("No verification code found. Please request a new one."));

        if (LocalDateTime.now().isAfter(token.getExpiresAt())) {
            tokenRepository.delete(token);
            throw new IllegalStateException("Verification code has expired. Please request a new one.");
        }

        if (!token.getCode().equals(code)) {
            rateLimitService.recordVerifyEmailFailure(email, ipAddress);
            throw new IllegalStateException("Invalid verification code");
        }

        user.setEmailVerified(true);
        user.setEmailVerifiedAt(LocalDateTime.now());
        user.setUsageStats(initializeUsageStats(user));
        userRepository.save(user);
        tokenRepository.delete(token);

        log.info("Email verified: {}", user.getEmail());
        return user;
    }

    @Transactional
    public void resendVerificationEmail(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("No account found with that email"));

        if (user.isEmailVerified()) {
            throw new IllegalStateException("Email is already verified");
        }

        tokenRepository.findByUser(user).ifPresent(existingToken -> {
            LocalDateTime cooldownEnd = existingToken.getLastResentAt().plusSeconds(RESEND_COOLDOWN_SECONDS);
            if (LocalDateTime.now().isBefore(cooldownEnd)) {
                long secondsLeft = Duration.between(LocalDateTime.now(), cooldownEnd).getSeconds();
                throw new IllegalStateException("Please wait " + secondsLeft + " seconds before requesting a new code");
            }
        });

        issueVerificationCode(user);
    }

    @Transactional
    public void requestPasswordReset(String email) {
        User user = userRepository.findByEmail(email).orElse(null);
        if (user == null || !user.isEmailVerified()) {
            log.info("Password reset requested for unknown/unverified email: {}", email);
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        passwordResetTokenRepository.findByUser(user).ifPresent(existingToken -> {
            LocalDateTime cooldownEnd = existingToken.getLastRequestedAt().plusSeconds(PASSWORD_RESET_COOLDOWN_SECONDS);
            if (now.isBefore(cooldownEnd)) {
                long secondsLeft = Duration.between(now, cooldownEnd).getSeconds();
                throw new IllegalStateException("Please wait " + secondsLeft + " seconds before requesting another reset email");
            }
        });

        String token = generateResetToken();
        passwordResetTokenRepository.findByUser(user).ifPresentOrElse(existing -> {
            existing.setToken(token);
            existing.setExpiresAt(now.plusMinutes(PASSWORD_RESET_EXPIRY_MINUTES));
            existing.setLastRequestedAt(now);
            passwordResetTokenRepository.save(existing);
        }, () -> passwordResetTokenRepository.save(PasswordResetToken.builder()
                .user(user)
                .token(token)
                .expiresAt(now.plusMinutes(PASSWORD_RESET_EXPIRY_MINUTES))
                .lastRequestedAt(now)
                .build()));

        String resetLink = ServletUriComponentsBuilder.fromCurrentRequest()
                .replacePath("/reset-password")
                .replaceQuery(null)
                .queryParam("token", token)
                .toUriString();

        emailService.sendPasswordResetEmail(user.getEmail(), user.getUsername(), resetLink);
        log.info("Password reset email sent to: {}", user.getEmail());
    }

    @Transactional
    public void resetPassword(String token, String newPassword, String confirmPassword) {
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("This password reset link is invalid or has already been used.");
        }
        if (!newPassword.equals(confirmPassword)) {
            throw new IllegalStateException("Passwords do not match");
        }
        if (newPassword.length() < 8 || !newPassword.matches("^(?=.*[A-Za-z])(?=.*\\d).*$")) {
            throw new IllegalStateException("Password must be at least 8 characters and include letters and numbers");
        }

        PasswordResetToken resetToken = passwordResetTokenRepository.findByToken(token)
                .orElseThrow(() -> new IllegalStateException("This password reset link is invalid or has already been used."));

        if (LocalDateTime.now().isAfter(resetToken.getExpiresAt())) {
            passwordResetTokenRepository.delete(resetToken);
            throw new IllegalStateException("This password reset link has expired. Please request a new one.");
        }

        User user = resetToken.getUser();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        passwordResetTokenRepository.delete(resetToken);

        authTokenService.revokeAllForUser(user);
        sessionRegistry.getAllSessions(new CustomUserDetails(user), false)
                .forEach(SessionInformation::expireNow);

        log.info("Password reset successfully, all sessions revoked: {}", user.getEmail());
    }

    private String generateResetToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private UsageStats initializeUsageStats(User user) {
        LocalDateTime now = LocalDateTime.now();
        return UsageStats.builder()
                .user(user)
                .createdAt(now)
                .lastResetAt(now)
                .validationsUsed(0)
                .conversionsUsed(0)
                .build();
    }

    @Transactional
    public void recordSuccessfulLogin(User user) {
        user.setLastLoginAt(LocalDateTime.now());
        userRepository.save(user);
        log.info("User logged in successfully: {}", user.getEmail());
    }

    private AuthResponse buildAuthResponse(User user) {
        int validationsUsed = user.getUsageStats() != null ? user.getUsageStats().getValidationsUsed() : 0;

        return AuthResponse.builder()
                .email(user.getEmail())
                .username(user.getUsername())
                .role(user.getRole())
                .validationsUsed(validationsUsed)
                .validationsLimit(validationsLimit)
                .build();
    }
}