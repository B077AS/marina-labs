package com.marina.labs.controller.api;

import com.marina.labs.model.dto.response.ErrorResponse;
import com.marina.labs.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

@RequestMapping("/api/service")
@Tag(name = "PDF Generation")
public interface PdfGenerationApi {

    @PostMapping(value = "/generate-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Convert an invoice to a human-readable PDF",
            description = """
                    Renders a PEPPOL / InvoiceNow XML document into a formatted PDF suitable for archiving, \
                    emailing to a counterparty, or manual review. The document is not re-validated as part of \
                    this call, pass through whatever XML you already have."""
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "PDF generated successfully",
                    content = @Content(mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary"))),
            @ApiResponse(responseCode = "400", description = "The file is missing, unreadable, or could not be rendered",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "message": "Document failed Peppol validation and cannot be converted. Run full validation to see detailed errors.",
                                      "error": "Bad Request",
                                      "status": 400,
                                      "timestamp": "2026-08-12T09:41:00"
                                    }"""))),
            @ApiResponse(responseCode = "401", description = "Missing or invalid `X-API-Key`",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "message": "X-API-Key header required",
                                      "error": "Unauthorized",
                                      "status": 401,
                                      "timestamp": "2026-08-12T09:41:00"
                                    }"""))),
            @ApiResponse(responseCode = "413", description = "The file exceeds the 15MB size limit",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "message": "Uploaded file exceeds the maximum allowed size of 15MB.",
                                      "error": "Payload Too Large",
                                      "status": 413,
                                      "timestamp": "2026-08-12T09:41:00"
                                    }"""))),
            @ApiResponse(responseCode = "429", description = "Monthly PDF conversion allowance reached for this account",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "message": "Conversion limit reached. You have used 25000/25000 conversions.",
                                      "error": "Too Many Requests",
                                      "status": 429,
                                      "timestamp": "2026-08-12T09:41:00"
                                    }""")))
    })
    ResponseEntity<?> generatePdf(
            @Parameter(description = "The invoice/document XML file to convert.", required = true)
            @RequestParam("file") MultipartFile file,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails principal);
}
