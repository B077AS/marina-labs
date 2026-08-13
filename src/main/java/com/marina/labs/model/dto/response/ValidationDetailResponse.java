package com.marina.labs.model.dto.response;

import com.marina.labs.model.dto.summary.ValidationErrorSummary;
import com.marina.labs.model.entity.ValidationRequest;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Data
@Builder
public class ValidationDetailResponse {
    private String validationId;
    private String correlationId;
    private String fileName;
    private Long fileSizeBytes;
    private String fileSizeFormatted;
    private String documentType;
    private String documentProfile;
    private String result;
    private Integer errorCount;
    private Integer warningCount;
    private Integer processingTimeMs;
    private LocalDateTime createdAt;
    private String createdAtFormatted;
    private List<ValidationErrorSummary> errors;
    private List<ValidationErrorSummary> warnings;
    private boolean hasErrors;
    private boolean hasWarnings;
    private boolean isValid;

    public static ValidationDetailResponse from(ValidationRequest validation) {
        List<ValidationErrorSummary> errors = validation.getErrors().stream()
                .filter(e -> "ERROR".equalsIgnoreCase(e.getSeverity().name()))
                .map(ValidationErrorSummary::from)
                .toList();

        List<ValidationErrorSummary> warnings = validation.getErrors().stream()
                .filter(e -> "WARNING".equalsIgnoreCase(e.getSeverity().name()))
                .map(ValidationErrorSummary::from)
                .toList();

        return ValidationDetailResponse.builder()
                .validationId(validation.getId().toString())
                .correlationId(validation.getCorrelationId())
                .fileName(validation.getFileName())
                .fileSizeBytes(validation.getFileSizeBytes())
                .fileSizeFormatted(formatFileSize(validation.getFileSizeBytes()))
                .documentType(validation.getInvoiceType() != null ? validation.getInvoiceType().name() : "Unknown")
                .documentProfile(validation.getDocumentProfile() != null ? validation.getDocumentProfile().name() : "Unknown")
                .result(validation.getResult().name())
                .errorCount(validation.getErrorCount())
                .warningCount(validation.getWarningCount())
                .processingTimeMs(validation.getProcessingTimeMs())
                .createdAt(validation.getCreatedAt())
                .createdAtFormatted(formatDateTime(validation.getCreatedAt()))
                .errors(errors)
                .warnings(warnings)
                .hasErrors(!errors.isEmpty())
                .hasWarnings(!warnings.isEmpty())
                .isValid(validation.getResult() == ValidationRequest.ValidationResult.VALID)
                .build();
    }

    private static String formatFileSize(Long bytes) {
        if (bytes == null) return "-";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1048576) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / 1048576.0);
    }

    private static String formatDateTime(LocalDateTime dateTime) {
        if (dateTime == null) return "-";
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("MMM dd, yyyy 'at' HH:mm");
        return dateTime.format(formatter);
    }
}