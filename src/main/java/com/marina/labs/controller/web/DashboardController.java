package com.marina.labs.controller.web;

import com.marina.labs.model.entity.*;
import com.marina.labs.model.dto.response.ValidationBulkResponse;
import com.marina.labs.model.dto.response.ValidationDetailResponse;
import com.marina.labs.model.dto.response.ValidationLogResponse;
import com.marina.labs.model.dto.response.ValidationWebResponse;
import com.marina.labs.model.dto.summary.MainDashboardStats;
import com.marina.labs.model.dto.summary.UsageInfo;
import com.marina.labs.model.dto.summary.ValidationDashboardHeader;
import com.marina.labs.model.dto.summary.ValidationRequestSummary;
import com.marina.labs.repository.ApiKeyRepository;
import com.marina.labs.repository.ValidationRequestRepository;
import com.marina.labs.security.CustomUserDetails;
import com.marina.labs.security.SecurityUtil;
import com.marina.labs.service.DashboardService;
import com.marina.labs.service.PdfConversionService;
import com.marina.labs.service.PeppolValidationService;
import com.marina.labs.service.ValidationReportService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Controller
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;
    private final ValidationRequestRepository validationRequestRepository;
    private final PeppolValidationService validationService;
    private final PdfConversionService pdfConversionService;
    private final ValidationReportService validationReportService;
    private final ApiKeyRepository apiKeyRepository;
    private final SecurityUtil securityUtil;

    @Value("${app.limits.max-service-keys}")
    private int maxServiceKeys;

    @GetMapping
    @Transactional(readOnly = true)
    public String dashboard(@RequestParam(required = false) Boolean welcome, Model model, HttpServletRequest request,
                             @AuthenticationPrincipal CustomUserDetails principal) {

        User currentUser = securityUtil.getCurrentUser(principal);

        MainDashboardStats stats = dashboardService.getStats(currentUser);
        UsageInfo usage = dashboardService.getUsageInfo(currentUser);

        model.addAttribute("user", currentUser);
        model.addAttribute("stats", stats);
        model.addAttribute("usage", usage);
        model.addAttribute("welcome", welcome != null && welcome);
        model.addAttribute("currentPath", request.getRequestURI());

        return "dashboard";
    }

    @GetMapping("/validations")
    public String validations(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Integer days,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String search,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            Model model,
            HttpServletRequest request,
            @AuthenticationPrincipal CustomUserDetails principal) {

        User currentUser = securityUtil.getCurrentUser(principal);

        // Default to 30 days if not specified
        int daysFilter = days != null ? days : 30;

        Page<ValidationRequestSummary> validationsPage = dashboardService.getValidations(
                currentUser, page, size, daysFilter, result, search);

        LocalDateTime startDate = LocalDateTime.now().minusDays(daysFilter);
        ValidationDashboardHeader stats = dashboardService.getValidationStats(
                currentUser, startDate, result, search);

        UsageInfo usage = dashboardService.getUsageInfo(currentUser);

        model.addAttribute("user", currentUser);
        model.addAttribute("validations", validationsPage.getContent());
        model.addAttribute("validationStats", stats);
        model.addAttribute("page", validationsPage);
        model.addAttribute("usage", usage);
        model.addAttribute("currentPath", request.getRequestURI());
        model.addAttribute("daysFilter", daysFilter);
        model.addAttribute("resultFilter", result != null ? result : "");
        model.addAttribute("searchFilter", search != null ? search : "");

        if ("true".equals(hxRequest)) {
            return "validations :: validationsContent";
        }

        return "validations";
    }


    @PostMapping("/validate")
    @ResponseBody
    public ResponseEntity<?> validateDocument(@RequestParam("file") MultipartFile file,
                                               @RequestParam(value = "correlationId", required = false) String correlationId,
                                               @AuthenticationPrincipal CustomUserDetails principal) {
        try {
            ValidationRequest result = validationService.validateDocument(file, securityUtil.getCurrentUser(principal), correlationId);

            return ResponseEntity.ok(ValidationWebResponse.builder()
                    .success(true)
                    .message("Validation completed successfully")
                    .validation(ValidationDetailResponse.from(result))
                    .build());
        } catch (IllegalStateException e) {
            return ResponseEntity.status(429).body(
                    ValidationWebResponse.builder()
                            .success(false)
                            .message(e.getMessage())
                            .error("TOO_MANY_REQUESTS")
                            .build()
            );
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(
                    ValidationWebResponse.builder()
                            .success(false)
                            .message(e.getMessage())
                            .error("DUPLICATE_CORRELATION_ID")
                            .build()
            );
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(
                    ValidationWebResponse.builder()
                            .success(false)
                            .message("Validation failed: " + e.getMessage())
                            .error("VALIDATION_ERROR")
                            .build()
            );
        }
    }

    @PostMapping("/validate/bulk")
    @ResponseBody
    public ResponseEntity<?> validateBulkDocuments(@RequestParam("file") MultipartFile zipFile,
                                                    @AuthenticationPrincipal CustomUserDetails principal) {
        try {
            ValidationBulkResponse result = validationService.validateBulkDocuments(zipFile, securityUtil.getCurrentUser(principal));
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Bulk validation completed",
                    "result", result
            ));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(429).body(Map.of(
                    "success", false,
                    "message", e.getMessage(),
                    "error", "TOO_MANY_REQUESTS"
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", "Bulk validation failed: " + e.getMessage(),
                    "error", "VALIDATION_ERROR"
            ));
        }
    }

    @GetMapping("/validations/{validationId}")
    @ResponseBody
    public ResponseEntity<?> getValidationDetail(@PathVariable UUID validationId,
                                                  @AuthenticationPrincipal CustomUserDetails principal) {
        try {
            User currentUser = securityUtil.getCurrentUser(principal);

            return validationRequestRepository
                    .findByIdAndUser(validationId, currentUser)
                    .map(validation -> ResponseEntity.ok(
                            ValidationWebResponse.builder()
                                    .success(true)
                                    .validation(ValidationDetailResponse.from(validation))
                                    .build()
                    ))
                    .orElse(ResponseEntity.notFound().build());
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(
                    ValidationWebResponse.builder()
                            .success(false)
                            .message("Failed to retrieve validation: " + e.getMessage())
                            .error("RETRIEVAL_ERROR")
                            .build()
            );
        }
    }

    @GetMapping("/validations/{validationId}/log")
    @ResponseBody
    public ResponseEntity<?> getValidationLog(@PathVariable UUID validationId,
                                               @AuthenticationPrincipal CustomUserDetails principal) {
        try {
            User currentUser = securityUtil.getCurrentUser(principal);

            return validationRequestRepository
                    .findByIdAndUser(validationId, currentUser)
                    .map(validation -> ResponseEntity.ok(
                            ValidationLogResponse.builder()
                                    .validationId(validation.getId().toString())
                                    .correlationId(validation.getCorrelationId())
                                    .fileName(validation.getFileName())
                                    .result(validation.getResult().name())
                                    .processingTimeMs(validation.getProcessingTimeMs())
                                    .log(validation.getValidationLog() != null ? validation.getValidationLog() : "No log available")
                                    .build()
                    ))
                    .orElse(ResponseEntity.notFound().build());
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "LOG_RETRIEVAL_ERROR",
                    "message", "Failed to retrieve validation log: " + e.getMessage()
            ));
        }
    }

    @GetMapping("/validations/{validationId}/report")
    @ResponseBody
    public ResponseEntity<?> downloadValidationReport(@PathVariable UUID validationId,
                                                        @AuthenticationPrincipal CustomUserDetails principal) {
        User currentUser = securityUtil.getCurrentUser(principal);

        return validationRequestRepository
                .findByIdAndUser(validationId, currentUser)
                .map(validation -> {
                    try {
                        byte[] pdfContent = validationReportService.generateReportPdf(validation);

                        String baseName = validation.getFileName() != null
                                ? validation.getFileName().replaceAll("\\.[^.]+$", "")
                                : validationId.toString();
                        String pdfFilename = "validation-report-" + baseName + ".pdf";

                        HttpHeaders headers = new HttpHeaders();
                        headers.setContentType(MediaType.APPLICATION_PDF);
                        headers.setContentDispositionFormData("attachment", pdfFilename);
                        headers.setContentLength(pdfContent.length);

                        return ResponseEntity.ok().headers(headers).body((Object) pdfContent);
                    } catch (Exception e) {
                        log.error("Failed to generate validation report PDF for {}", validationId, e);
                        return ResponseEntity.internalServerError().body((Object) Map.of(
                                "success", false,
                                "message", "Failed to generate report: " + e.getMessage(),
                                "error", "REPORT_GENERATION_ERROR"
                        ));
                    }
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/convert")
    public String convertPage(Model model, HttpServletRequest request,
                               @AuthenticationPrincipal CustomUserDetails principal) {

        User currentUser = securityUtil.getCurrentUser(principal);

        model.addAttribute("user", currentUser);
        model.addAttribute("usage", dashboardService.getUsageInfo(currentUser));
        model.addAttribute("currentPath", request.getRequestURI());

        return "convert";
    }

    @PostMapping("/convert")
    @ResponseBody
    public ResponseEntity<?> convertDocument(@RequestParam("file") MultipartFile file,
                                              @AuthenticationPrincipal CustomUserDetails principal) {
        try {
            byte[] pdfContent = pdfConversionService.convertToPdf(file, securityUtil.getCurrentUser(principal));

            String originalFilename = file.getOriginalFilename();
            String pdfFilename = originalFilename != null
                    ? originalFilename.replaceAll("\\.(xml|XML)$", ".pdf")
                    : "document.pdf";

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentDispositionFormData("attachment", pdfFilename);
            headers.setContentLength(pdfContent.length);

            return ResponseEntity.ok()
                    .headers(headers)
                    .body(pdfContent);

        } catch (IllegalStateException e) {
            return ResponseEntity.status(429).body(Map.of(
                    "success", false,
                    "message", e.getMessage(),
                    "error", "TOO_MANY_REQUESTS"
            ));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "success", false,
                    "message", "Unable to process document: " + e.getMessage(),
                    "error", "CONVERSION_ERROR"
            ));
        }
    }

    @GetMapping("/api-keys")
    public String apiKeysPage(Model model, HttpServletRequest request,
                               @AuthenticationPrincipal CustomUserDetails principal) {
        try {
            User user = securityUtil.getCurrentUser(principal);

            List<ApiKey> serviceKeys = apiKeyRepository.findByUserOrderByCreatedAtDesc(user);

            long totalKeys = serviceKeys.size();
            long activeKeysCount = serviceKeys.stream()
                    .filter(ApiKey::getIsActive)
                    .count();
            long inactiveKeysCount = totalKeys - activeKeysCount;
            boolean unlimitedKeys = user.getRole() == User.Role.SUPER_ADMIN;
            long unusedKeysCount = unlimitedKeys ? 0 : Math.max(0, maxServiceKeys - activeKeysCount);

            model.addAttribute("serviceKeys", serviceKeys);
            model.addAttribute("serviceKeysCount", activeKeysCount);
            model.addAttribute("activeKeysCount", activeKeysCount);
            model.addAttribute("inactiveKeysCount", inactiveKeysCount);
            model.addAttribute("unusedKeysCount", unusedKeysCount);
            model.addAttribute("maxServiceKeys", maxServiceKeys);
            model.addAttribute("unlimitedKeys", unlimitedKeys);
            model.addAttribute("user", user);
            model.addAttribute("usage", dashboardService.getUsageInfo(user));
            model.addAttribute("currentPath", request.getRequestURI());

            return "api-keys";

        } catch (Exception e) {
            log.error("Error loading API keys page", e);
            model.addAttribute("error", "Failed to load API keys");
            return "error";
        }
    }
}