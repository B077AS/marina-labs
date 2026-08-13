package com.marina.labs.security;

import com.marina.labs.model.entity.User;
import com.marina.labs.service.AuthTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class RememberMeAuthenticationFilter extends OncePerRequestFilter {

    private final AuthTokenService authTokenService;
    private final SessionEstablisher sessionEstablisher;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/css/") || path.startsWith("/js/") || path.startsWith("/images/")
                || path.equals("/favicon.svg") || path.startsWith("/api/service/");
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                     @NonNull FilterChain filterChain) throws ServletException, IOException {

        var existing = SecurityContextHolder.getContext().getAuthentication();
        if (existing != null && existing.isAuthenticated()) {
            filterChain.doFilter(request, response);
            return;
        }

        Optional<User> restored = authTokenService.tryFastRestoreFromAccessToken(request);
        if (restored.isEmpty()) {
            restored = authTokenService.tryRestoreFromRefreshToken(request, response);
        }

        restored.ifPresent(user -> {
            sessionEstablisher.establish(user, request, response);
            log.debug("Restored session for remember-me user: {}", user.getEmail());
        });

        filterChain.doFilter(request, response);
    }
}
