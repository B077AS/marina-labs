package com.marina.labs.security;

import com.google.gson.Gson;
import com.marina.labs.model.dto.response.ErrorResponse;
import com.marina.labs.model.dto.summary.ApiKeyValidationResult;
import com.marina.labs.service.ApiKeyService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;

@Slf4j
@Component
@RequiredArgsConstructor
public class ApiKeyFilter extends OncePerRequestFilter {

    private final ApiKeyService apiKeyService;
    private final UserDetailsService userDetailsService;
    private final Gson gson;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull FilterChain filterChain) throws ServletException, IOException {

        String requestPath = request.getRequestURI();

        if (!requestPath.startsWith("/api/service")) {
            filterChain.doFilter(request, response);
            return;
        }

        String apiKey = extractApiKey(request);

        if (apiKey == null) {
            sendUnauthorizedResponse(response, "X-API-Key header required");
            return;
        }

        ApiKeyValidationResult result = apiKeyService.validateApiKey(apiKey );

        if (!result.isValid()) {
            log.warn("Invalid API key attempt from IP: {}", request.getRemoteAddr());
            sendUnauthorizedResponse(response, result.getErrorMessage());
            return;
        }

        try {
            UserDetails userDetails = userDetailsService.loadUserByUsername(result.getUser().getEmail());

            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(
                            userDetails,
                            null,
                            Collections.singletonList(new SimpleGrantedAuthority("SERVICE_USER"))
                    );

            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

            request.setAttribute("apiKeyId", result.getApiKey().getId());

            SecurityContextHolder.getContext().setAuthentication(authentication);

            log.debug("API key authenticated for user: {}", result.getUser().getEmail());

        } catch (Exception e) {
            log.error("Failed to authenticate API key user: {}", e.getMessage());
            sendErrorResponse(response, "Authentication failed");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private String extractApiKey(HttpServletRequest request) {
        String header = request.getHeader("X-API-Key");
        if (header == null || header.trim().isEmpty()) {
            return null;
        }
        return header.trim();
    }

    private void sendUnauthorizedResponse(HttpServletResponse response, String message) throws IOException {
        writeError(response, HttpStatus.UNAUTHORIZED, message);
    }

    private void sendErrorResponse(HttpServletResponse response, String message) throws IOException {
        writeError(response, HttpStatus.INTERNAL_SERVER_ERROR, message);
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(gson.toJson(ErrorResponse.of(status, message).getBody()));
    }
}