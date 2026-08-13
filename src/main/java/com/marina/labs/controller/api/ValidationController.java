package com.marina.labs.controller.api;

import com.marina.labs.model.entity.User;
import com.marina.labs.model.entity.ValidationRequest;
import com.marina.labs.model.dto.response.ValidationBulkResponse;
import com.marina.labs.model.dto.response.ErrorResponse;
import com.marina.labs.model.dto.response.ValidationLogResponse;
import com.marina.labs.model.dto.response.ValidationApiResponse;
import com.marina.labs.model.dto.summary.ValidationErrorSummary;
import com.marina.labs.repository.ValidationRequestRepository;
import com.marina.labs.security.CustomUserDetails;
import com.marina.labs.security.SecurityUtil;
import com.marina.labs.service.PeppolValidationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class ValidationController implements ValidationApi {

    private final PeppolValidationService validationService;
    private final ValidationRequestRepository validationRequestRepository;
    private final SecurityUtil securityUtil;

    @Override
    public ResponseEntity<?> validateDocument(MultipartFile file, String correlationId, CustomUserDetails principal) {
        try {
            ValidationRequest result = validationService.validateDocument(file, securityUtil.getCurrentUser(principal), correlationId);

            return ResponseEntity.ok(ValidationApiResponse.builder()
                    .filename(file.getOriginalFilename())
                    .validationId(result.getId().toString())
                    .correlationId(result.getCorrelationId())
                    .documentType(result.getInvoiceType() != null ? result.getInvoiceType().name() : "UNKNOWN")
                    .documentProfile(result.getDocumentProfile() != null ? result.getDocumentProfile().name() : "UNKNOWN")
                    .result(result.getResult().name())
                    .errorCount(result.getErrorCount())
                    .warningCount(result.getWarningCount())
                    .processingTimeMs(result.getProcessingTimeMs())
                    .errors(ValidationErrorSummary.fromList(result.getErrors()))
                    .build());
        } catch (IllegalStateException e) {
            return ErrorResponse.of(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
        } catch (IllegalArgumentException e) {
            return ErrorResponse.of(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            return ErrorResponse.of(HttpStatus.BAD_REQUEST, "Validation failed: " + e.getMessage());
        }
    }

    @Override
    public ResponseEntity<?> validateBulkDocuments(MultipartFile zipFile, CustomUserDetails principal) {
        try {
            ValidationBulkResponse result = validationService.validateBulkDocuments(zipFile, securityUtil.getCurrentUser(principal));
            return ResponseEntity.ok(result);
        } catch (IllegalStateException e) {
            return ErrorResponse.of(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
        } catch (Exception e) {
            return ErrorResponse.of(HttpStatus.BAD_REQUEST, "Bulk validation failed: " + e.getMessage());
        }
    }

    @Override
    public ResponseEntity<?> getValidationLog(String validationId, String idType, CustomUserDetails principal) {
        try {
            User currentUser = securityUtil.getCurrentUser(principal);

            var validationOpt = switch (idType.toLowerCase()) {
                case "correlationid" -> validationRequestRepository.findByCorrelationIdAndUser(validationId, currentUser);
                case "id" -> {
                    try {
                        yield validationRequestRepository.findByIdAndUser(UUID.fromString(validationId), currentUser);
                    } catch (IllegalArgumentException e) {
                        yield java.util.Optional.<ValidationRequest>empty();
                    }
                }
                default -> throw new IllegalArgumentException("idType must be either 'id' or 'correlationId'");
            };

            return validationOpt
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
        } catch (IllegalArgumentException e) {
            return ErrorResponse.of(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            return ErrorResponse.of(HttpStatus.BAD_REQUEST, "Failed to retrieve validation log: " + e.getMessage());
        }
    }
}
