package com.marina.labs.service;

import com.marina.labs.model.entity.User;
import com.marina.labs.model.entity.UsageStats;
import com.marina.labs.model.entity.ValidationError;
import com.marina.labs.model.entity.ValidationRequest;
import com.marina.labs.model.enums.DocumentProfile;
import com.marina.labs.repository.UsageStatsRepository;
import com.marina.labs.utils.DocumentTypeDetector;
import com.marina.labs.model.dto.summary.DocumentTypeSummary;
import com.marina.labs.utils.SchematronValidator;
import com.marina.labs.utils.XmlSchemaValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PdfConversionService {

    private static final String VALIDATION_FAILED_MESSAGE =
            "Document failed Peppol validation and cannot be converted. Run full validation to see detailed errors.";

    private final DocumentTypeDetector documentTypeDetector;
    private final XmlSchemaValidator xmlSchemaValidator;
    private final SchematronValidator schematronValidator;
    private final PdfGenerationService pdfGenerationService;
    private final UsageStatsRepository usageStatsRepository;

    @Value("${app.limits.pdf-conversions}")
    private int conversionsLimit;

    @Transactional
    public byte[] convertToPdf(MultipartFile file, User user) throws Exception {
        UsageStats usageStats = user.getUsageStats();

        if (user.getRole() != User.Role.SUPER_ADMIN
                && usageStats.getConversionsUsed() >= conversionsLimit) {
            throw new IllegalStateException(
                    String.format("Conversion limit reached. You have used %d/%d conversions.",
                            usageStats.getConversionsUsed(),
                            conversionsLimit));
        }

        byte[] xmlContent = file.getBytes();
        String xmlString = new String(xmlContent);

        Document document = parseXml(xmlContent);
        DocumentTypeSummary docType = documentTypeDetector.detectDocumentType(document);
        log.info("PDF conversion - detected document type: {} - {}", docType.getDocumentProfile(), docType.getInvoiceType());

        ValidationRequest scratchRequest = ValidationRequest.builder()
                .fileName(file.getOriginalFilename())
                .invoiceType(docType.getInvoiceType())
                .documentProfile(docType.getDocumentProfile())
                .build();

        List<ValidationError> allErrors = new ArrayList<>();

        if (docType.getDocumentProfile() == DocumentProfile.GST_INVOICENOW) {
            allErrors.addAll(schematronValidator.validate(document, docType, scratchRequest));
        } else {
            List<ValidationError> schemaErrors = xmlSchemaValidator.validate(xmlString, docType, scratchRequest);
            allErrors.addAll(schemaErrors);

            if (schemaErrors.stream().noneMatch(e -> e.getSeverity() == ValidationError.ErrorSeverity.ERROR)) {
                allErrors.addAll(schematronValidator.validate(document, docType, scratchRequest));
            }
        }

        boolean hasErrors = allErrors.stream().anyMatch(e -> e.getSeverity() == ValidationError.ErrorSeverity.ERROR);

        if (hasErrors) {
            log.info("PDF conversion rejected - document failed validation with {} error(s)",
                    allErrors.stream().filter(e -> e.getSeverity() == ValidationError.ErrorSeverity.ERROR).count());
            incrementConversionCounter(usageStats);
            throw new IllegalArgumentException(VALIDATION_FAILED_MESSAGE);
        }

        byte[] pdfBytes = pdfGenerationService.generatePdf(document, docType);
        incrementConversionCounter(usageStats);

        return pdfBytes;
    }

    private void incrementConversionCounter(UsageStats usageStats) {
        usageStats.setConversionsUsed(usageStats.getConversionsUsed() + 1);
        usageStatsRepository.save(usageStats);

        log.info("Incremented conversion counter for user {}: {}/{}",
                usageStats.getUser().getEmail(),
                usageStats.getConversionsUsed(),
                conversionsLimit);
    }

    private Document parseXml(byte[] xmlContent) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        DocumentBuilder builder = factory.newDocumentBuilder();
        return builder.parse(new ByteArrayInputStream(xmlContent));
    }
}
