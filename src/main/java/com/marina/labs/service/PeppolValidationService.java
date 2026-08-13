package com.marina.labs.service;

import com.marina.labs.model.dto.summary.DocumentTypeSummary;
import com.marina.labs.model.entity.ValidationError;
import com.marina.labs.model.entity.ValidationRequest;
import com.marina.labs.model.entity.User;
import com.marina.labs.model.entity.UsageStats;
import com.marina.labs.model.dto.response.ValidationBulkResponse;
import com.marina.labs.model.dto.response.ValidationApiResponse;
import com.marina.labs.model.dto.summary.ValidationErrorSummary;
import com.marina.labs.model.enums.DocumentProfile;
import com.marina.labs.repository.ValidationRequestRepository;
import com.marina.labs.repository.UsageStatsRepository;
import com.marina.labs.utils.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Slf4j
@Service
@RequiredArgsConstructor
public class PeppolValidationService {

    private final ValidationRequestRepository validationRequestRepository;
    private final UsageStatsRepository usageStatsRepository;
    private final DocumentTypeDetector documentTypeDetector;
    private final XmlSchemaValidator xmlSchemaValidator;
    private final SchematronValidator schematronValidator;

    @Value("${app.limits.validations}")
    private int validationsLimit;

    private static final int MAX_BULK_FILES = 100;

    @Transactional
    public ValidationRequest validateDocument(MultipartFile file, User user) throws Exception {
        return validateDocument(file, user, null);
    }

    @Transactional
    public ValidationRequest validateDocument(MultipartFile file, User user, String correlationId) throws Exception {
        long startTime = System.currentTimeMillis();

        UsageStats usageStats = user.getUsageStats();

        if (user.getRole() != User.Role.SUPER_ADMIN
                && usageStats.getValidationsUsed() >= validationsLimit) {
            throw new IllegalStateException(
                    String.format("Validation limit reached. You have used %d/%d validations.",
                            usageStats.getValidationsUsed(),
                            validationsLimit));
        }

        if (correlationId != null && !correlationId.isBlank()
                && validationRequestRepository.findByCorrelationIdAndUser(correlationId, user).isPresent()) {
            throw new IllegalArgumentException("Correlation ID '" + correlationId + "' is already in use");
        }

        byte[] xmlContent = file.getBytes();
        String xmlString = new String(xmlContent);

        ValidationRequest request = ValidationRequest.builder()
                .correlationId(correlationId != null && !correlationId.isBlank() ? correlationId : null)
                .fileName(file.getOriginalFilename())
                .fileSizeBytes(file.getSize())
                .user(user)
                .build();

        request.addLogEntry(String.format("Validation started for file: %s (%d bytes)", file.getOriginalFilename(), file.getSize()));

        List<ValidationError> allErrors = new ArrayList<>();
        boolean validationCompleted = false;

        try {
            long parseStart = System.currentTimeMillis();
            request.addLogEntry("Starting XML parsing...");

            Document document = parseXml(xmlContent);

            long parseDuration = System.currentTimeMillis() - parseStart;
            request.addLogEntry(String.format("XML parsing completed in %d ms", parseDuration));

            long detectionStart = System.currentTimeMillis();
            request.addLogEntry("Starting document type detection...");

            DocumentTypeSummary docType = documentTypeDetector.detectDocumentType(document);

            long detectionDuration = System.currentTimeMillis() - detectionStart;

            String rootElement = document.getDocumentElement().getLocalName();
            String namespace = document.getDocumentElement().getNamespaceURI();
            request.addLogEntry(String.format("Root element: %s, Namespace: %s", rootElement, namespace));

            String customizationId = getCustomizationId(document);
            String profileId = getProfileId(document);
            request.addLogEntry(String.format("CustomizationID: %s, ProfileID: %s",
                    customizationId != null ? customizationId : "N/A",
                    profileId != null ? profileId : "N/A"));

            request.addLogEntry(String.format("Detected document type: %s (took %d ms)",
                    docType.getDocumentProfile(), detectionDuration));

            log.info("Detected document type: {}", docType.getDocumentProfile());

            request.setDocumentProfile(docType.getDocumentProfile());

            if (docType.getInvoiceType() != null) {
                request.setInvoiceType(docType.getInvoiceType());
                request.addLogEntry(String.format("Document invoice type: %s", docType.getInvoiceType()));
            }

            if (docType.getDocumentProfile() == DocumentProfile.GST_INVOICENOW) {
                log.info("GST InvoiceNow detected - skipping XSD validation, only running Schematron");
                request.addLogEntry("GST InvoiceNow detected - skipping XSD validation");

                long schematronStart = System.currentTimeMillis();
                request.addLogEntry("Starting Schematron validation...");

                List<ValidationError> schematronErrors = schematronValidator.validate(document, docType, request);
                allErrors.addAll(schematronErrors);

                long schematronDuration = System.currentTimeMillis() - schematronStart;
                int errorCount = (int) schematronErrors.stream().filter(e -> e.getSeverity() == ValidationError.ErrorSeverity.ERROR).count();
                int warningCount = (int) schematronErrors.stream().filter(e -> e.getSeverity() == ValidationError.ErrorSeverity.WARNING).count();

                request.addLogEntry(String.format("Schematron validation completed in %d ms: %d errors, %d warnings", schematronDuration, errorCount, warningCount));

            } else {
                long xsdStart = System.currentTimeMillis();
                request.addLogEntry("Starting XSD validation...");
                request.addLogEntry(String.format("Detected document type for XSD validation: %s", rootElement));

                List<ValidationError> schemaErrors = xmlSchemaValidator.validate(xmlString, docType, request);
                allErrors.addAll(schemaErrors);

                long xsdDuration = System.currentTimeMillis() - xsdStart;

                if (schemaErrors.isEmpty()) {
                    request.addLogEntry(String.format("XSD validation passed (took %d ms)", xsdDuration));
                } else {
                    request.addLogEntry(String.format("XSD validation completed with %d errors in %d ms", schemaErrors.size(), xsdDuration));
                }

                if (schemaErrors.stream().noneMatch(e -> e.getSeverity() == ValidationError.ErrorSeverity.ERROR)) {
                    long schematronStart = System.currentTimeMillis();
                    request.addLogEntry("Starting Schematron validation...");

                    List<ValidationError> schematronErrors = schematronValidator.validate(document, docType, request);
                    allErrors.addAll(schematronErrors);

                    long schematronDuration = System.currentTimeMillis() - schematronStart;
                    int errorCount = (int) schematronErrors.stream().filter(e -> e.getSeverity() == ValidationError.ErrorSeverity.ERROR).count();
                    int warningCount = (int) schematronErrors.stream().filter(e -> e.getSeverity() == ValidationError.ErrorSeverity.WARNING).count();

                    request.addLogEntry(String.format("Schematron validation completed in %d ms: %d errors, %d warnings", schematronDuration, errorCount, warningCount));
                } else {
                    request.addLogEntry("Skipping Schematron validation due to XSD errors");
                }
            }

            long errorCount = allErrors.stream().filter(e -> e.getSeverity() == ValidationError.ErrorSeverity.ERROR).count();
            long warningCount = allErrors.stream().filter(e -> e.getSeverity() == ValidationError.ErrorSeverity.WARNING).count();

            request.setErrorCount((int) errorCount);
            request.setWarningCount((int) warningCount);
            request.setResult(errorCount > 0 ? ValidationRequest.ValidationResult.INVALID : ValidationRequest.ValidationResult.VALID);

            long totalDuration = System.currentTimeMillis() - startTime;
            request.addLogEntry(String.format("Validation completed: %s - Total errors: %d, Total warnings: %d, Total time: %d ms",
                    request.getResult(), errorCount, warningCount, totalDuration));

            validationCompleted = true;

        } catch (Exception e) {
            log.error("Validation error", e);
            request.addLogEntry(String.format("ERROR: Validation failed - %s", e.getMessage()));
            request.setResult(ValidationRequest.ValidationResult.ERROR);

            ValidationError error = ValidationError.builder()
                    .validationRequest(request)
                    .severity(ValidationError.ErrorSeverity.ERROR)
                    .category(ValidationError.ErrorCategory.XML_SCHEMA)
                    .errorCode("VALIDATION-ERROR")
                    .message("Failed to validate document: " + e.getMessage())
                    .build();
            allErrors.add(error);

            request.setErrorCount(1);
            request.setWarningCount(0);

            validationCompleted = false;
        }

        request.setErrors(allErrors);
        request.setProcessingTimeMs((int) (System.currentTimeMillis() - startTime));

        request.finalizeLog();

        ValidationRequest savedRequest = validationRequestRepository.save(request);

        if (validationCompleted) {
            incrementValidationCounter(usageStats);
            log.info("Validation counter incremented for user {}", user.getEmail());
        }

        return savedRequest;
    }

    private void incrementValidationCounter(UsageStats usageStats) {
        usageStats.setValidationsUsed(usageStats.getValidationsUsed() + 1);
        usageStatsRepository.save(usageStats);

        log.info("Incremented validation counter for user {}: {}/{}",
                usageStats.getUser().getEmail(),
                usageStats.getValidationsUsed(),
                validationsLimit);
    }

    private Document parseXml(byte[] xmlContent) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        DocumentBuilder builder = factory.newDocumentBuilder();
        return builder.parse(new ByteArrayInputStream(xmlContent));
    }

    private String getCustomizationId(Document document) {
        try {
            javax.xml.xpath.XPath xpath = javax.xml.xpath.XPathFactory.newInstance().newXPath();
            return (String) xpath.evaluate("//*[local-name()='CustomizationID']/text()",
                    document, javax.xml.xpath.XPathConstants.STRING);
        } catch (Exception e) {
            return null;
        }
    }

    private String getProfileId(Document document) {
        try {
            javax.xml.xpath.XPath xpath = javax.xml.xpath.XPathFactory.newInstance().newXPath();
            return (String) xpath.evaluate("//*[local-name()='ProfileID']/text()",
                    document, javax.xml.xpath.XPathConstants.STRING);
        } catch (Exception e) {
            return null;
        }
    }

    @Transactional
    public ValidationBulkResponse validateBulkDocuments(MultipartFile zipFile, User user) throws Exception {
        long startTime = System.currentTimeMillis();

        UsageStats usageStats = user.getUsageStats();
        boolean unlimited = user.getRole() == User.Role.SUPER_ADMIN;

        if (!isZipFile(zipFile)) {
            throw new IllegalArgumentException("Uploaded file must be a ZIP archive");
        }

        int entryCount = 0;
        try (ZipInputStream countStream = new ZipInputStream(zipFile.getInputStream())) {
            ZipEntry countEntry;
            while ((countEntry = countStream.getNextEntry()) != null) {
                if (!countEntry.isDirectory()) {
                    entryCount++;
                }
                countStream.closeEntry();
            }
        }
        if (entryCount > MAX_BULK_FILES) {
            throw new IllegalArgumentException(
                    "ZIP archive contains " + entryCount + " files, exceeding the limit of " + MAX_BULK_FILES);
        }

        List<ValidationApiResponse> results = new ArrayList<>();
        int processedFiles = 0;
        int skippedFiles = 0;
        int errorFiles = 0;
        int validFiles = 0;
        int invalidFiles = 0;

        try (ZipInputStream zis = new ZipInputStream(zipFile.getInputStream())) {
            ZipEntry entry;

            while ((entry = zis.getNextEntry()) != null) {
                String filename = entry.getName();

                if (entry.isDirectory()) {
                    continue;
                }

                if (!isXmlFile(filename)) {
                    results.add(ValidationApiResponse.builder()
                            .filename(filename)
                            .result("SKIPPED")
                            .errorCount(0)
                            .warningCount(0)
                            .errors(List.of(createSkipError("Not an XML file")))
                            .build());
                    skippedFiles++;
                    zis.closeEntry();
                    continue;
                }

                if (!unlimited && usageStats.getValidationsUsed() >= validationsLimit) {
                    results.add(ValidationApiResponse.builder()
                            .filename(filename)
                            .result("SKIPPED")
                            .errorCount(0)
                            .warningCount(0)
                            .errors(List.of(createSkipError(
                                    String.format("Validation limit reached (%d/%d)",
                                            usageStats.getValidationsUsed(),
                                            validationsLimit))))
                            .build());
                    skippedFiles++;
                    zis.closeEntry();
                    continue;
                }

                byte[] fileContent = readZipEntry(zis);

                MultipartFile mockFile = createMockMultipartFile(filename, fileContent);

                try {
                    ValidationRequest validationResult = validateDocument(mockFile, user);

                    results.add(ValidationApiResponse.builder()
                            .filename(filename)
                            .validationId(validationResult.getId().toString())
                            .correlationId(validationResult.getCorrelationId())
                            .documentProfile(validationResult.getDocumentProfile() != null ? validationResult.getDocumentProfile().name() : "UNKNOWN")
                            .documentType(validationResult.getInvoiceType() != null ? validationResult.getInvoiceType().name() : "UNKNOWN")
                            .result(validationResult.getResult().name())
                            .errorCount(validationResult.getErrorCount())
                            .warningCount(validationResult.getWarningCount())
                            .processingTimeMs(validationResult.getProcessingTimeMs())
                            .errors(ValidationErrorSummary.fromList(validationResult.getErrors()))
                            .build());

                    processedFiles++;
                    if (validationResult.getResult() == ValidationRequest.ValidationResult.VALID) {
                        validFiles++;
                    } else if (validationResult.getResult() == ValidationRequest.ValidationResult.INVALID) {
                        invalidFiles++;
                    } else {
                        errorFiles++;
                    }

                } catch (IllegalStateException e) {
                    throw e;
                } catch (Exception e) {
                    log.error("Error validating file {} in ZIP: {}", filename, e.getMessage());
                    results.add(ValidationApiResponse.builder()
                            .filename(filename)
                            .result("ERROR")
                            .errorCount(1)
                            .warningCount(0)
                            .errors(List.of(createErrorObject("Validation error: " + e.getMessage())))
                            .build());
                    errorFiles++;
                }

                zis.closeEntry();
            }
        }

        long totalTime = System.currentTimeMillis() - startTime;

        return ValidationBulkResponse.builder()
                .totalFiles(results.size())
                .processedFiles(processedFiles)
                .validFiles(validFiles)
                .invalidFiles(invalidFiles)
                .skippedFiles(skippedFiles)
                .errorFiles(errorFiles)
                .totalProcessingTimeMs(totalTime)
                .results(results)
                .build();
    }

    private ValidationErrorSummary createSkipError(String message) {
        return ValidationErrorSummary.builder()
                .severity(ValidationError.ErrorSeverity.WARNING.name())
                .category(ValidationError.ErrorCategory.XML_SCHEMA.name())
                .errorCode("SKIPPED")
                .message(message)
                .build();
    }

    private ValidationErrorSummary createErrorObject(String message) {
        return ValidationErrorSummary.builder()
                .severity(ValidationError.ErrorSeverity.ERROR.name())
                .category(ValidationError.ErrorCategory.XML_SCHEMA.name())
                .errorCode("VALIDATION-ERROR")
                .message(message)
                .build();
    }

    private boolean isZipFile(MultipartFile file) {
        String contentType = file.getContentType();
        String filename = file.getOriginalFilename();

        return (contentType != null && contentType.equals("application/zip")) ||
                (filename != null && filename.toLowerCase().endsWith(".zip"));
    }

    private boolean isXmlFile(String filename) {
        String lower = filename.toLowerCase();
        return lower.endsWith(".xml") || lower.endsWith(".xmls");
    }

    private byte[] readZipEntry(ZipInputStream zis) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int len;
        while ((len = zis.read(buffer)) > 0) {
            baos.write(buffer, 0, len);
        }
        return baos.toByteArray();
    }

    private MultipartFile createMockMultipartFile(String filename, byte[] content) {
        return new MultipartFile() {
            @Override
            public String getName() {
                return "file";
            }

            @Override
            public String getOriginalFilename() {
                return filename;
            }

            @Override
            public String getContentType() {
                return "application/xml";
            }

            @Override
            public boolean isEmpty() {
                return content.length == 0;
            }

            @Override
            public long getSize() {
                return content.length;
            }

            @Override
            public byte[] getBytes() {
                return content;
            }

            @Override
            public InputStream getInputStream() {
                return new ByteArrayInputStream(content);
            }

            @Override
            public void transferTo(File dest) {
                throw new UnsupportedOperationException();
            }
        };
    }
}