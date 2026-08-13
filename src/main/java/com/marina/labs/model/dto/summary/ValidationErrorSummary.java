package com.marina.labs.model.dto.summary;

import com.marina.labs.model.entity.ValidationError;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "A single rule violation or warning raised while validating a document.")
public class ValidationErrorSummary {

    @Schema(description = "How serious this finding is. Only `ERROR` affects the document's overall `result`.", example = "ERROR")
    private String severity;

    @Schema(description = """
            Which rule set this finding came from: \
            `XML_SCHEMA` invalid XML structure, \
            `UBL_STRUCTURE` invalid UBL format, \
            `PEPPOL_RULES` PEPPOL business rules, \
            `SINGAPORE_RULES` PINT-SG specific rules, \
            `CORNER5_RULES` IRAS InvoiceNow (Corner 5) requirements, \
            `GST_VALIDATION` GST registration number issues, \
            `CALCULATION` amount/total mismatches.""",
            example = "PEPPOL_RULES")
    private String category;

    @Schema(description = "Machine-readable rule identifier.", example = "BR-CO-25")
    private String errorCode;

    @Schema(description = "Human-readable explanation of the finding.", example = "A payable amount (BT-115) below zero requires an invoice type code (BT-3) that supports negative amounts")
    private String message;

    @Schema(description = "XPath into the source document pinpointing the offending element, when available.",
            example = "/Invoice/cac:LegalMonetaryTotal/cbc:PayableAmount", nullable = true)
    private String xpath;

    public static ValidationErrorSummary from(ValidationError error) {
        return ValidationErrorSummary.builder()
                .severity(error.getSeverity() != null ? error.getSeverity().name() : null)
                .category(error.getCategory() != null ? error.getCategory().name() : null)
                .errorCode(error.getErrorCode())
                .message(error.getMessage())
                .xpath(error.getXpath())
                .build();
    }

    public static List<ValidationErrorSummary> fromList(List<ValidationError> errors) {
        return errors == null ? List.of() : errors.stream().map(ValidationErrorSummary::from).toList();
    }
}
