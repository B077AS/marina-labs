package com.marina.labs.service;

import com.marina.labs.model.entity.RefreshToken;
import com.marina.labs.model.entity.User;
import com.marina.labs.repository.RefreshTokenRepository;
import com.marina.labs.repository.UserRepository;
import com.marina.labs.security.RsaKeyPairLoader;
import com.marina.labs.utils.ClientIpUtil;
import com.marina.labs.utils.CookieUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthTokenService {

    private static final String ACCESS_COOKIE_NAME = "ml_at";
    private static final String REFRESH_COOKIE_NAME = "ml_rt";
    private static final String ACCESS_TOKEN_AUDIENCE = "user-session";
    private static final Duration REUSE_GRACE = Duration.ofSeconds(30);
    private static final int MAX_CHAIN_HOPS = 3;

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${jwt.issuer:marina-labs}")
    private String issuer;

    @Value("${jwt.access-token.expiration:900}")
    private long accessTokenExpirationSeconds;

    @Value("${jwt.refresh-token.expiration:2592000}")
    private long refreshTokenExpirationSeconds;

    @Value("${auth-tokens.directory:keys/auth-tokens}")
    private String authTokensDirectory;

    @Value("${auth-tokens.private-key-file:auth_private.pem}")
    private String privateKeyFileName;

    @Value("${auth-tokens.public-key-file:auth_public.pem}")
    private String publicKeyFileName;

    private PrivateKey privateKey;
    private PublicKey publicKey;

    @PostConstruct
    public void init() {
        try {
            var keyPair = RsaKeyPairLoader.loadOrGenerate(authTokensDirectory, privateKeyFileName, publicKeyFileName);
            this.privateKey = keyPair.getPrivate();
            this.publicKey = keyPair.getPublic();
            log.info("Auth token signing keys initialized from {}", authTokensDirectory);
        } catch (Exception e) {
            log.error("Failed to initialize auth token signing keys", e);
            throw new RuntimeException("Failed to initialize auth token signing keys", e);
        }
    }

    @Transactional
    public void issueRememberMeTokens(User user, HttpServletRequest request, HttpServletResponse response) {
        CookieUtil.set(response, request, ACCESS_COOKIE_NAME, createAccessTokenJwt(user),
                Duration.ofSeconds(accessTokenExpirationSeconds), "Lax");

        String rawRefresh = generateRawToken();
        RefreshToken refreshToken = RefreshToken.builder()
                .user(user)
                .tokenHash(hash(rawRefresh))
                .expiresAt(LocalDateTime.now().plusSeconds(refreshTokenExpirationSeconds))
                .userAgent(truncate(request.getHeader("User-Agent"), 512))
                .ipAddress(ClientIpUtil.getClientIpAddress(request))
                .build();
        refreshTokenRepository.save(refreshToken);

        CookieUtil.set(response, request, REFRESH_COOKIE_NAME, rawRefresh,
                Duration.ofSeconds(refreshTokenExpirationSeconds), "Strict");
    }

    public Optional<User> tryFastRestoreFromAccessToken(HttpServletRequest request) {
        String jwt = CookieUtil.readCookie(request, ACCESS_COOKIE_NAME);
        if (jwt == null || jwt.isBlank()) {
            return Optional.empty();
        }

        try {
            Claims claims = Jwts.parser().verifyWith(publicKey).build().parseSignedClaims(jwt).getPayload();
            String audience = claims.getAudience().iterator().next();
            if (!ACCESS_TOKEN_AUDIENCE.equals(audience)) {
                return Optional.empty();
            }
            UUID userId = UUID.fromString(claims.getSubject());
            return userRepository.findById(userId);
        } catch (ExpiredJwtException e) {
            return Optional.empty();
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("Invalid access token presented: {}", e.getMessage());
            return Optional.empty();
        }
    }

    @Transactional
    public Optional<User> tryRestoreFromRefreshToken(HttpServletRequest request, HttpServletResponse response) {
        String raw = CookieUtil.readCookie(request, REFRESH_COOKIE_NAME);
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }

        RefreshToken token = refreshTokenRepository.findByTokenHash(hash(raw)).orElse(null);
        if (token == null) {
            clearCookies(request, response);
            return Optional.empty();
        }

        int hops = 0;
        while (token.getRevokedAt() != null) {
            boolean withinGrace = token.getRevokedAt().isAfter(LocalDateTime.now().minus(REUSE_GRACE));
            if (!withinGrace || token.getReplacedByHash() == null || hops >= MAX_CHAIN_HOPS) {
                log.warn("Refresh token reuse detected for user {} - revoking all remember-me sessions",
                        token.getUser().getEmail());
                refreshTokenRepository.revokeAllForUser(token.getUser(), LocalDateTime.now());
                clearCookies(request, response);
                return Optional.empty();
            }
            token = refreshTokenRepository.findByTokenHash(token.getReplacedByHash()).orElse(null);
            if (token == null) {
                clearCookies(request, response);
                return Optional.empty();
            }
            hops++;
        }

        if (!token.isActive()) {
            clearCookies(request, response);
            return Optional.empty();
        }

        User user = token.getUser();
        rotate(token, user, request, response);
        return Optional.of(user);
    }

    @Transactional
    public void revokeCurrentRefreshToken(HttpServletRequest request, HttpServletResponse response) {
        String raw = CookieUtil.readCookie(request, REFRESH_COOKIE_NAME);
        if (raw != null && !raw.isBlank()) {
            refreshTokenRepository.findByTokenHash(hash(raw)).ifPresent(t -> {
                t.setRevokedAt(LocalDateTime.now());
                refreshTokenRepository.save(t);
            });
        }
        clearCookies(request, response);
    }

    @Transactional
    public void revokeAllForUser(User user) {
        refreshTokenRepository.revokeAllForUser(user, LocalDateTime.now());
    }

    private void rotate(RefreshToken oldToken, User user, HttpServletRequest request, HttpServletResponse response) {
        String rawRefresh = generateRawToken();
        String newHash = hash(rawRefresh);

        RefreshToken newToken = RefreshToken.builder()
                .user(user)
                .tokenHash(newHash)
                .expiresAt(LocalDateTime.now().plusSeconds(refreshTokenExpirationSeconds))
                .userAgent(truncate(request.getHeader("User-Agent"), 512))
                .ipAddress(ClientIpUtil.getClientIpAddress(request))
                .build();
        refreshTokenRepository.save(newToken);

        oldToken.setRevokedAt(LocalDateTime.now());
        oldToken.setReplacedByHash(newHash);
        refreshTokenRepository.save(oldToken);

        CookieUtil.set(response, request, REFRESH_COOKIE_NAME, rawRefresh,
                Duration.ofSeconds(refreshTokenExpirationSeconds), "Strict");
        CookieUtil.set(response, request, ACCESS_COOKIE_NAME, createAccessTokenJwt(user),
                Duration.ofSeconds(accessTokenExpirationSeconds), "Lax");
    }

    private void clearCookies(HttpServletRequest request, HttpServletResponse response) {
        CookieUtil.clear(response, request, ACCESS_COOKIE_NAME);
        CookieUtil.clear(response, request, REFRESH_COOKIE_NAME);
    }

    private String createAccessTokenJwt(User user) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + accessTokenExpirationSeconds * 1000L);

        return Jwts.builder()
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("role", user.getRole().name())
                .issuer(issuer + "-auth")
                .audience().add(ACCESS_TOKEN_AUDIENCE).and()
                .issuedAt(now)
                .expiration(expiry)
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }

    private String generateRawToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hashed.length * 2);
            for (byte b : hashed) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
