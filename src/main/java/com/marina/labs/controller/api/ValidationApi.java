package com.marina.labs.controller.api;

import com.marina.labs.model.dto.response.ErrorResponse;
import com.marina.labs.model.dto.response.ValidationApiResponse;
import com.marina.labs.model.dto.response.ValidationBulkResponse;
import com.marina.labs.model.dto.response.ValidationLogResponse;
import com.marina.labs.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RequestMapping("/api/service/validation")
@Tag(name = "Invoice Validation")
public interface ValidationApi {

    @PostMapping(value = "/invoice", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Validate a single invoice",
            description = """
                    Validates one PEPPOL / InvoiceNow XML document (invoice, credit note, order, and related \
                    message types) against XML schema, UBL structure, PEPPOL business rules, and the \
                    Singapore-specific PINT-SG / IRAS InvoiceNow (Corner 5) rules.

                    The document type and profile are detected automatically from the XML content, there is \
                    no need to declare them up front. A `200` response means validation *ran successfully*; \
                    check the `result` field to see whether the document itself passed."""
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Validation completed (the document may still be `INVALID`, check `result`)",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ValidationApiResponse.class))),
            @ApiResponse(responseCode = "400", description = "The file is missing, unreadable, or not a well-formed XML document",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "message": "Validation failed: Content is not allowed in prolog.",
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
            @ApiResponse(responseCode = "429", description = "Monthly validation allowance reached for this account",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "message": "Validation limit reached. You have used 100000/100000 validations.",
                                      "error": "Too Many Requests",
                                      "status": 429,
                                      "timestamp": "2026-08-12T09:41:00"
                                    }""")))
    })
    ResponseEntity<?> validateDocument(
            @Parameter(description = "The invoice/document XML file to validate.", required = true)
            @RequestParam("file") MultipartFile file,
            @Parameter(description = "Optional caller-supplied reference (e.g. your own invoice or order ID). Echoed back in the response and, if set, can be used later via `idType=correlationId` on the log lookup endpoint instead of the generated `validationId`.")
            @RequestParam(value = "correlationId", required = false) String correlationId,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails principal);

    @PostMapping(value = "/bulk", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Validate a batch of invoices (ZIP)",
            description = """
                    Validates every XML document inside a ZIP archive in one call and returns an aggregate \
                    summary plus a per-file breakdown, the same result shape as `POST /invoice`, repeated \
                    for each file found in the archive. Non-XML entries are skipped rather than failing the \
                    whole batch.

                    **Limits:** the archive itself may not exceed **15MB**, and may not contain more than \
                    **100 files**. Archives outside either limit are rejected before any file is validated."""
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Batch processed (individual files may still be `INVALID`, check each entry's `result`)",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ValidationBulkResponse.class))),
            @ApiResponse(responseCode = "400", description = "The uploaded file is missing, not a readable ZIP archive, or contains more than 100 files",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "message": "ZIP archive contains 137 files, exceeding the limit of 100",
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
            @ApiResponse(responseCode = "413", description = "The archive exceeds the 15MB size limit",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "message": "Uploaded file exceeds the maximum allowed size of 15MB.",
                                      "error": "Payload Too Large",
                                      "status": 413,
                                      "timestamp": "2026-08-12T09:41:00"
                                    }"""))),
            @ApiResponse(responseCode = "429", description = "Monthly validation allowance reached for this account",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "message": "Validation limit reached. You have used 100000/100000 validations.",
                                      "error": "Too Many Requests",
                                      "status": 429,
                                      "timestamp": "2026-08-12T09:41:00"
                                    }""")))
    })
    ResponseEntity<?> validateBulkDocuments(
            @Parameter(description = "A ZIP archive containing one or more invoice/document XML files. Max 15MB, max 100 files.", required = true)
            @RequestParam("file") MultipartFile zipFile,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails principal);

    @GetMapping("/{validationId}/log")
    @Operation(
            summary = "Retrieve a validation result by ID",
            description = """
                    Looks up a previously-run validation and returns its full detail, including the complete \
                    human-readable log, the same trace shown in the dashboard. Records can only be \
                    retrieved by the service key that created them."""
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Validation found",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ValidationLogResponse.class))),
            @ApiResponse(responseCode = "400", description = "`idType` is not `id` or `correlationId`, or `validationId` is not a valid UUID for `idType=id`",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "message": "idType must be either 'id' or 'correlationId'",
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
            @ApiResponse(responseCode = "404", description = "No validation matches this ID for the authenticated account", content = @Content)
    })
    ResponseEntity<?> getValidationLog(
            @Parameter(description = "Either the internal `validationId` UUID, or the caller-supplied `correlationId`, see `idType`.", example = "8f14e45f-ceea-467e-add8-3f4054942e28")
            @PathVariable String validationId,
            @Parameter(description = "Which identifier `validationId` refers to.", in = ParameterIn.QUERY, schema = @Schema(allowableValues = {"id", "correlationId"}, defaultValue = "id"))
            @RequestParam(value = "idType", defaultValue = "id") String idType,
            @Parameter(hidden = true) @AuthenticationPrincipal CustomUserDetails principal);
}
