package com.marina.labs.service;

import com.marina.labs.model.dto.response.ValidationAnonymousResponse;
import com.marina.labs.model.dto.summary.DocumentTypeSummary;
import com.marina.labs.utils.DocumentTypeDetector;
import com.marina.labs.utils.SchematronValidator;
import com.marina.labs.utils.XmlSchemaValidator;
import com.marina.labs.model.entity.ValidationError;
import com.marina.labs.model.entity.ValidationRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnonymousValidationService {

    private final DocumentTypeDetector documentTypeDetector;
    private final XmlSchemaValidator xmlSchemaValidator;
    private final SchematronValidator schematronValidator;

    public ValidationAnonymousResponse validateAnonymous(String xmlContent, String filename) {
        long startTime = System.currentTimeMillis();

        try {
            // Parse XML
            DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
            dbFactory.setNamespaceAware(true);
            DocumentBuilder dBuilder = dbFactory.newDocumentBuilder();
            Document document = dBuilder.parse(new ByteArrayInputStream(xmlContent.getBytes()));

            // Detect document type
            DocumentTypeSummary docType = documentTypeDetector.detectDocumentType(document);
            log.info("Anonymous validation - Document type: {}", docType.getDocumentProfile());

            // Create temporary validation request for logging (not saved)
            ValidationRequest tempRequest = ValidationRequest.builder()
                    .fileName(filename)
                    .invoiceType(docType.getInvoiceType())
                    .documentProfile(docType.getDocumentProfile())
                    .build();

            // XSD Validation
            List<ValidationError> xsdErrors = xmlSchemaValidator.validate(xmlContent, docType, tempRequest);

            // Schematron Validation (only if XSD passes)
            List<ValidationError> schematronErrors = List.of();
            if (xsdErrors.isEmpty()) {
                schematronErrors = schematronValidator.validate(document, docType, tempRequest);
            }

            // Combine all errors
            List<ValidationError> allErrors = new java.util.ArrayList<>(xsdErrors);
            allErrors.addAll(schematronErrors);

            // Count errors and warnings
            long errorCount = allErrors.stream()
                    .filter(e -> e.getSeverity() == ValidationError.ErrorSeverity.ERROR)
                    .count();
            long warningCount = allErrors.stream()
                    .filter(e -> e.getSeverity() == ValidationError.ErrorSeverity.WARNING)
                    .count();

            // Determine result
            ValidationRequest.ValidationResult result;
            if (errorCount > 0) {
                result = ValidationRequest.ValidationResult.INVALID;
            } else if (warningCount > 0) {
                result = ValidationRequest.ValidationResult.VALID;
            } else {
                result = ValidationRequest.ValidationResult.VALID;
            }

            int processingTimeMs = (int) (System.currentTimeMillis() - startTime);

            return ValidationAnonymousResponse.builder()
                    .filename(filename)
                    .documentType(docType.getInvoiceType() != null ? docType.getInvoiceType().name() : "UNKNOWN")
                    .documentProfile(docType.getDocumentProfile().name())
                    .result(result.name())
                    .errorCount((int) errorCount)
                    .warningCount((int) warningCount)
                    .processingTimeMs(processingTimeMs)
                    .build();

        } catch (Exception e) {
            log.error("Anonymous validation error", e);
            int processingTimeMs = (int) (System.currentTimeMillis() - startTime);

            return ValidationAnonymousResponse.builder()
                    .filename(filename)
                    .result(ValidationRequest.ValidationResult.ERROR.name())
                    .errorCount(1)
                    .warningCount(0)
                    .processingTimeMs(processingTimeMs)
                    .build();
        }
    }
}