package com.marina.labs.model.dto.response;

import com.marina.labs.model.dto.summary.ValidationErrorSummary;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
@Schema(description = "Result of validating a single invoice/document.")
public class ValidationApiResponse {

    @Schema(description = "Original filename as uploaded.", example = "invoice-2026-08.xml")
    private String filename;

    @Schema(description = "Internal UUID assigned to this validation. Use it (with `idType=id`, the default) to retrieve the full log later.",
            example = "8f14e45f-ceea-467e-add8-3f4054942e28")
    private String validationId;

    @Schema(description = "Echo of the caller-supplied `correlationId`, if one was provided when validating.",
            example = "ORD-2026-00931", nullable = true)
    private String correlationId;

    @Schema(description = "Detected document type, or `UNKNOWN` if it could not be determined.",
            example = "INVOICE", allowableValues = {"INVOICE", "CREDIT_NOTE", "ORDER", "ORDER_RESPONSE",
            "ORDER_CHANGE", "ORDER_CANCELLATION", "APPLICATION_RESPONSE", "UNKNOWN"})
    private String documentType;

    @Schema(description = "Detected PEPPOL/PINT-SG document profile, or `UNKNOWN` if it could not be determined.",
            example = "PINT_SG_BILLING")
    private String documentProfile;

    @Schema(description = "Overall outcome of the validation.", example = "VALID",
            allowableValues = {"VALID", "INVALID", "ERROR"})
    private String result;

    @Schema(description = "Number of blocking rule violations found.", example = "0")
    private Integer errorCount;

    @Schema(description = "Number of non-blocking warnings found.", example = "1")
    private Integer warningCount;

    @Schema(description = "Server-side processing time for this validation, in milliseconds.", example = "184")
    private Integer processingTimeMs;

    @Schema(description = "Every rule violation and warning raised during validation, empty when `result` is `VALID`.")
    private List<ValidationErrorSummary> errors;
}
