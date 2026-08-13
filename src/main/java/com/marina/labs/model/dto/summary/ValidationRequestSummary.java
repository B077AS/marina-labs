package com.marina.labs.model.dto.summary;

import com.marina.labs.model.enums.InvoiceType;
import com.marina.labs.model.entity.ValidationRequest;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ValidationRequestSummary {

    private UUID id;
    private String correlationId;
    private InvoiceType invoiceType;
    private ValidationRequest.ValidationResult result;
    private Integer errorCount;
    private Integer warningCount;
    private Long fileSizeBytes;
    private Integer processingTimeMs;
    private LocalDateTime createdAt;

    public static ValidationRequestSummary from(ValidationRequest request) {
        return ValidationRequestSummary.builder()
                .id(request.getId())
                .correlationId(request.getCorrelationId())
                .invoiceType(request.getInvoiceType())
                .result(request.getResult())
                .errorCount(request.getErrorCount())
                .warningCount(request.getWarningCount())
                .fileSizeBytes(request.getFileSizeBytes())
                .processingTimeMs(request.getProcessingTimeMs())
                .createdAt(request.getCreatedAt())
                .build();
    }
}