package com.marina.labs.model.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Full detail for a previously-run validation, looked up by ID or correlation ID.")
public class ValidationLogResponse {

    @Schema(description = "Internal UUID of the validation.", example = "8f14e45f-ceea-467e-add8-3f4054942e28")
    private String validationId;

    @Schema(description = "Caller-supplied reference, if one was provided at validation time.",
            example = "ORD-2026-00931", nullable = true)
    private String correlationId;

    @Schema(description = "Original filename as uploaded.", example = "invoice-2026-08.xml")
    private String fileName;

    @Schema(description = "Overall outcome of the validation.", example = "VALID",
            allowableValues = {"VALID", "INVALID", "ERROR"})
    private String result;

    @Schema(description = "Server-side processing time for this validation, in milliseconds.", example = "184")
    private int processingTimeMs;

    @Schema(description = "Full, human-readable validation log, the same trace shown in the dashboard.")
    private String log;
}
