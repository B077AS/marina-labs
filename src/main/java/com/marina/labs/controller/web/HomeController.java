package com.marina.labs.controller.web;

import com.marina.labs.model.entity.ValidationRequest;
import com.marina.labs.model.dto.response.ErrorResponse;
import com.marina.labs.model.dto.response.ValidationAnonymousResponse;
import com.marina.labs.security.CustomUserDetails;
import com.marina.labs.security.SecurityUtil;
import com.marina.labs.service.AnonymousValidationService;
import com.marina.labs.service.PeppolValidationService;
import com.marina.labs.utils.AnonymousRateLimiter;
import com.marina.labs.utils.ClientIpUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@Slf4j
@Controller
@RequiredArgsConstructor
public class HomeController {

    private final AnonymousValidationService anonymousValidationService;
    private final AnonymousRateLimiter rateLimiter;
    private final PeppolValidationService validationService;
    private final SecurityUtil securityUtil;

    @GetMapping("/")
    public String global() {
        return "redirect:/home";
    }

    @GetMapping("/home")
    public String home(Model model, HttpServletRequest request, @AuthenticationPrincipal CustomUserDetails principal) {
        boolean isAuthenticated = principal != null;

        model.addAttribute("isAuthenticated", isAuthenticated);
        if (isAuthenticated) {
            model.addAttribute("user", securityUtil.getCurrentUser(principal));
        } else {
            String ipAddress = ClientIpUtil.getClientIpAddress(request);
            int remaining = rateLimiter.getRemainingValidations(ipAddress);
            model.addAttribute("remainingValidations", remaining);
            model.addAttribute("maxValidations", rateLimiter.getMaxValidationsPerDay());
        }

        return "home";
    }

    @PostMapping("/home/validate")
    @ResponseBody
    public ResponseEntity<?> quickValidate(@RequestParam("file") MultipartFile file, HttpServletRequest request,
                                            @AuthenticationPrincipal CustomUserDetails principal) {

        boolean isAuthenticated = principal != null;

        if (isAuthenticated) {
            try {
                if (file.isEmpty()) {
                    return ErrorResponse.of(HttpStatus.BAD_REQUEST, "Please upload a file");
                }

                if (!file.getOriginalFilename().toLowerCase().endsWith(".xml")) {
                    return ErrorResponse.of(HttpStatus.BAD_REQUEST, "Only XML files are supported");
                }

                ValidationRequest validationEntity = validationService.validateDocument(file, securityUtil.getCurrentUser(principal));
                log.info("Validation complete. ID: {}", validationEntity.getId());

                Map<String, Object> response = Map.of(
                        "authenticated", true,
                        "validationId", validationEntity.getId().toString(),
                        "validation", Map.of(
                                "fileName", validationEntity.getFileName() != null ? validationEntity.getFileName() : "Unknown",
                                "documentType", validationEntity.getInvoiceType() != null ? validationEntity.getInvoiceType().toString() : "Unknown",
                                "documentProfile", validationEntity.getDocumentProfile() != null ? validationEntity.getDocumentProfile().toString() : "Unknown",
                                "result", validationEntity.getResult().toString(),
                                "errorCount", validationEntity.getErrorCount(),
                                "warningCount", validationEntity.getWarningCount(),
                                "processingTime", (validationEntity.getProcessingTimeMs() != null ? validationEntity.getProcessingTimeMs() : 0) + "ms"
                        )
                );

                return ResponseEntity.ok(response);

            } catch (Exception e) {
                log.error("Error during authenticated validation", e);
                return ErrorResponse.of(HttpStatus.INTERNAL_SERVER_ERROR, "An error occurred during validation: " + e.getMessage());
            }
        }

        String ipAddress = ClientIpUtil.getClientIpAddress(request);
        log.info("Processing anonymous validation from IP: {}", ipAddress);

        boolean rateLimitAllowed = rateLimiter.isAllowed(ipAddress);

        if (!rateLimitAllowed) {
            int remaining = rateLimiter.getRemainingValidations(ipAddress);

            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of(
                            "error", "RATE_LIMIT_EXCEEDED",
                            "message", "You have reached the daily limit of " + rateLimiter.getMaxValidationsPerDay() + " validations.",
                            "remaining", remaining,
                            "limit", rateLimiter.getMaxValidationsPerDay()
                    ));
        }

        if (file.isEmpty()) {
            return ErrorResponse.of(HttpStatus.BAD_REQUEST, "Please upload a file");
        }

        if (!file.getOriginalFilename().toLowerCase().endsWith(".xml")) {
            return ErrorResponse.of(HttpStatus.BAD_REQUEST, "Only XML files are supported");
        }

        if (file.getSize() > 5 * 1024 * 1024) {
            return ErrorResponse.of(HttpStatus.BAD_REQUEST, "File size exceeds 5MB limit");
        }

        try {
            String xmlContent = new String(file.getBytes());

            ValidationAnonymousResponse response = anonymousValidationService.validateAnonymous(xmlContent, file.getOriginalFilename());

            rateLimiter.recordValidation(ipAddress, file.getOriginalFilename(), response.getDocumentType(), response.getResult());

            int remaining = rateLimiter.getRemainingValidations(ipAddress);

            Map<String, Object> responseMap = Map.of(
                    "authenticated", false,
                    "validation", response,
                    "remaining", remaining,
                    "limit", rateLimiter.getMaxValidationsPerDay()
            );

            return ResponseEntity.ok(responseMap);
        } catch (Exception e) {
            log.error("Error during anonymous validation", e);
            return ErrorResponse.of(HttpStatus.INTERNAL_SERVER_ERROR, "An error occurred during validation: " + e.getMessage());
        }
    }
}