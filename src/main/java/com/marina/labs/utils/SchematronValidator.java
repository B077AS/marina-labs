package com.marina.labs.utils;

import com.helger.collection.commons.ICommonsList;
import com.helger.schematron.sch.SchematronResourceSCH;
import com.helger.schematron.svrl.SVRLFailedAssert;
import com.helger.schematron.svrl.SVRLHelper;
import com.helger.schematron.svrl.SVRLSuccessfulReport;
import com.helger.schematron.svrl.jaxb.SchematronOutputType;
import com.marina.labs.model.dto.summary.DocumentTypeSummary;
import com.marina.labs.model.enums.DocumentProfile;
import com.marina.labs.model.enums.InvoiceType;
import com.marina.labs.model.entity.ValidationError;
import com.marina.labs.model.entity.ValidationRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.URIResolver;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
public class SchematronValidator {

    private final XPath xpath = XPathFactory.newInstance().newXPath();

    private static class CodelistURIResolver implements URIResolver {
        private final String baseFolder;
        private final String docTypeFolder; // "trn-invoice" or "trn-creditnote"

        public CodelistURIResolver(String baseFolder, String docTypeFolder) {
            this.baseFolder = baseFolder;
            this.docTypeFolder = docTypeFolder;
        }

        @Override
        public Source resolve(String href, String base) throws TransformerException {
            try {
                log.debug("Resolving href: {} (base: {})", href, base);

                // Handle codelist files - direct path construction
                if (href.contains("codelist/") || href.endsWith(".gc")) {
                    String cleanHref = href.replaceAll("^\\.\\./", "");

                    // Direct path: validation/{baseFolder}/{docTypeFolder}/{cleanHref}
                    String resourcePath = "validation/" + baseFolder + "/" + docTypeFolder + "/" + cleanHref;

                    ClassPathResource resource = new ClassPathResource(resourcePath);
                    if (resource.exists()) {
                        log.debug("Loaded codelist from: {}", resourcePath);
                        return new StreamSource(resource.getInputStream(), resource.getURL().toString());
                    }

                    log.warn("Codelist not found at: {}", resourcePath);
                    return null;
                }

                // For other files, try relative to base
                if (base != null && !base.isEmpty()) {
                    try {
                        String parentPath = base.substring(0, base.lastIndexOf('/') + 1);
                        String fullPath = parentPath + href;
                        ClassPathResource resource = new ClassPathResource(fullPath);
                        if (resource.exists()) {
                            return new StreamSource(resource.getInputStream(), resource.getURL().toString());
                        }
                    } catch (Exception e) {
                        log.debug("Could not resolve relative to base", e);
                    }
                }

                log.warn("Could not resolve: {}", href);
                return null;
            } catch (Exception e) {
                log.error("Error resolving URI: {} (base: {})", href, base, e);
                throw new TransformerException("Failed to resolve URI: " + href, e);
            }
        }
    }

    public List<ValidationError> validate(Document document, DocumentTypeSummary docType, ValidationRequest request) {
        List<ValidationError> errors = new ArrayList<>();

        // Check if document is wrapped in StandardBusinessDocument and extract if needed
        Document docToValidate = document;
        String rootElement = document.getDocumentElement().getLocalName();

        if ("StandardBusinessDocument".equals(rootElement)) {
            log.info("Detected StandardBusinessDocument wrapper - extracting inner document for Schematron validation");
            request.addLogEntry("Extracting inner document from StandardBusinessDocument for Schematron validation");

            try {
                String extracted = XmlSchemaValidator.extractInnerDocumentIfNeeded(documentToString(document));

                DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
                dbFactory.setNamespaceAware(true);
                DocumentBuilder dBuilder = dbFactory.newDocumentBuilder();
                docToValidate = dBuilder.parse(new ByteArrayInputStream(extracted.getBytes()));

                request.addLogEntry("Inner document extracted for Schematron validation");
            } catch (Exception e) {
                log.error("Failed to extract inner document for Schematron validation", e);
                ValidationError error = ValidationError.builder()
                        .validationRequest(request)
                        .severity(ValidationError.ErrorSeverity.ERROR)
                        .category(ValidationError.ErrorCategory.PEPPOL_RULES)
                        .errorCode("SCHEMATRON-EXTRACTION-ERROR")
                        .message("Failed to extract inner document from StandardBusinessDocument wrapper")
                        .build();
                errors.add(error);
                request.addLogEntry("ERROR: Failed to extract inner document for Schematron validation");
                return errors;
            }
        }

        // Detect actual document type and profile from XML
        String actualDocType = detectDocumentType(docToValidate);
        String customizationId = getCustomizationId(docToValidate);
        String profileId = getProfileId(docToValidate);

        log.info("Detected document type: {}, CustomizationID: {}, ProfileID: {}", actualDocType, customizationId, profileId);
        request.addLogEntry(String.format("Detected document type: %s, CustomizationID: %s, ProfileID: %s",
                actualDocType, customizationId != null ? customizationId : "N/A",
                profileId != null ? profileId : "N/A"));

        List<String> schematronFiles = getSchematronFiles(docType, actualDocType, customizationId, profileId);

        Document documentForSchematron = docToValidate;
        if (docType.getDocumentProfile() == DocumentProfile.GST_INVOICENOW
                && "StandardBusinessDocument".equals(rootElement)) {
            documentForSchematron = document;
        }

        for (String schematronPath : schematronFiles) {
            validateWithSchematron(documentForSchematron, schematronPath, docType, request, errors);
        }

        log.info("Schematron validation found {} errors/warnings", errors.size());
        return errors;
    }

    /**
     * Validate document against a single Schematron file with codelist support
     */
    private void validateWithSchematron(Document docToValidate, String schematronPath,
                                        DocumentTypeSummary docType, ValidationRequest request,
                                        List<ValidationError> errors) {
        try {
            log.info("Validating against Schematron: {}", schematronPath);
            request.addLogEntry(String.format("Validating against Schematron: %s", schematronPath));

            File schematronFile = new ClassPathResource("validation/" + schematronPath).getFile();
            SchematronResourceSCH schematron = SchematronResourceSCH.fromFile(schematronFile);

            // Set custom URI resolver for documents that use codelists
            // Currently only PINT documents use codelists, but this can be extended
            if (shouldUseCodelistResolver(docType.getDocumentProfile())) {
                String baseFolder = docType.getResourceFolder();
                String docTypeFolder = docType.getInvoiceType() == InvoiceType.INVOICE ? "trn-invoice" : "trn-creditnote";

                log.info("Setting up codelist resolver for {} validation, path: {}/{}",
                        docType.getDocumentProfile(), baseFolder, docTypeFolder);
                request.addLogEntry("Setting up codelist validation for " + docType.getDocumentProfile());

                schematron.setURIResolver(new CodelistURIResolver(baseFolder, docTypeFolder));
            }

            if (!schematron.isValidSchematron()) {
                log.error("Invalid Schematron file: {}", schematronPath);
                request.addLogEntry(String.format("ERROR: Invalid Schematron file: %s", schematronPath));
                return;
            }

            SchematronOutputType output = schematron.applySchematronValidationToSVRL(new DOMSource(docToValidate));

            if (output != null) {
                processSchematronOutput(output, request, errors, schematronPath);
            }

        } catch (Exception e) {
            log.error("Schematron validation error for {}", schematronPath, e);
            request.addLogEntry(String.format("Schematron validation error for %s: %s", schematronPath, e.getMessage()));

            ValidationError error = ValidationError.builder()
                    .validationRequest(request)
                    .severity(ValidationError.ErrorSeverity.ERROR)
                    .category(ValidationError.ErrorCategory.PEPPOL_RULES)
                    .errorCode("SCHEMATRON-ERROR")
                    .message("Schematron validation failed for " + schematronPath + ": " + e.getMessage())
                    .build();
            errors.add(error);
        }
    }

    /**
     * Process Schematron validation output
     */
    private void processSchematronOutput(SchematronOutputType output, ValidationRequest request,
                                         List<ValidationError> errors, String schematronPath) {
        ICommonsList<SVRLFailedAssert> failedAsserts = SVRLHelper.getAllFailedAssertions(output);
        for (SVRLFailedAssert failedAssert : failedAsserts) {
            ValidationError error = ValidationError.builder()
                    .validationRequest(request)
                    .severity(determineSeverity(failedAssert.getFlag().toString()))
                    .category(determineCategory(failedAssert.getID(), schematronPath))
                    .errorCode(failedAssert.getID() != null ? failedAssert.getID() : "UNKNOWN")
                    .message(failedAssert.getText())
                    .xpath(failedAssert.getLocation())
                    .build();
            errors.add(error);

            request.addLogEntry(String.format("Schematron %s [%s]: %s",
                    error.getSeverity(), error.getErrorCode(), failedAssert.getText()));
        }

        ICommonsList<SVRLSuccessfulReport> reports = SVRLHelper.getAllSuccessfulReports(output);
        for (SVRLSuccessfulReport report : reports) {
            ValidationError error = ValidationError.builder()
                    .validationRequest(request)
                    .severity(ValidationError.ErrorSeverity.INFO)
                    .category(determineCategory(report.getID(), schematronPath))
                    .errorCode(report.getID() != null ? report.getID() : "INFO")
                    .message(report.getText())
                    .xpath(report.getLocation())
                    .build();
            errors.add(error);
        }

        int assertCount = failedAsserts.size();
        if (assertCount > 0) {
            request.addLogEntry(String.format("Schematron %s completed: %d issues found",
                    schematronPath, assertCount));
        } else {
            request.addLogEntry(String.format("Schematron %s completed: No issues found", schematronPath));
        }
    }

    /**
     * Determines if a validation category requires codelist resolution
     */
    private boolean shouldUseCodelistResolver(DocumentProfile category) {
        switch (category) {
            case PINT_SG_BILLING:
                return true;
            // Add other categories here if they start using codelists
            case SG_PEPPOL_BIS_BILLING_3_0:
            case SG_PEPPOL_BIS_INVOICE_RESPONSE_3:
            case SG_PEPPOL_BIS_ORDER_ONLY_3:
            case SG_PEPPOL_BIS_ORDERING_3:
            case SG_PEPPOL_BIS_ADVANCED_ORDERING_3:
            case SG_PEPPOL_BIS_ORDER_AGREEMENT_3:
            case SG_BIS_ORDER_BALANCE_1_0:
            case GST_INVOICENOW:
            default:
                return false;
        }
    }

    private String detectDocumentType(Document document) {
        try {
            String rootElement = document.getDocumentElement().getLocalName();
            log.debug("Root element detected for Schematron: {}", rootElement);
            return rootElement;
        } catch (Exception e) {
            log.error("Error detecting document type", e);
            return "UNKNOWN";
        }
    }

    private String getCustomizationId(Document document) {
        try {
            return (String) xpath.evaluate("//*[local-name()='CustomizationID']/text()", document, XPathConstants.STRING);
        } catch (Exception e) {
            log.debug("Could not extract CustomizationID", e);
            return null;
        }
    }

    private String getProfileId(Document document) {
        try {
            return (String) xpath.evaluate("//*[local-name()='ProfileID']/text()", document, XPathConstants.STRING);
        } catch (Exception e) {
            log.debug("Could not extract ProfileID", e);
            return null;
        }
    }

    private List<String> getSchematronFiles(DocumentTypeSummary docType, String actualDocType, String customizationId, String profileId) {
        List<String> files = new ArrayList<>();
        String folder = docType.getResourceFolder();

        switch (docType.getDocumentProfile()) {
            case SG_PEPPOL_BIS_BILLING_3_0:
                files.add(folder + "/schematron/SG-Subset-CEN-EN16931-UBL.sch");
                files.add(folder + "/schematron/SG-Subset-PEPPOL-EN16931-UBL.sch");
                files.add(folder + "/schematron/SG-Billing3-UBL.sch");
                break;

            case SG_PEPPOL_BIS_INVOICE_RESPONSE_3:
                files.add(folder + "/schematron/PEPPOLBIS-T111.sch");
                break;

            case SG_PEPPOL_BIS_ORDER_ONLY_3:
                files.add(folder + "/schematron/PEPPOLBIS-T01.sch");
                break;

            case SG_PEPPOL_BIS_ORDERING_3:
                addOrderingSchematronFiles(files, folder, actualDocType, customizationId, profileId);
                break;

            case SG_PEPPOL_BIS_ADVANCED_ORDERING_3:
                addAdvancedOrderingSchematronFiles(files, folder, actualDocType);
                break;

            case SG_PEPPOL_BIS_ORDER_AGREEMENT_3:
                addOrderAgreementSchematronFiles(files, folder, actualDocType, customizationId);
                break;

            case SG_BIS_ORDER_BALANCE_1_0:
                files.add(folder + "/schematron/SGBIS-TOB.sch");
                break;

            case PINT_SG_BILLING:
                String docTypeFolder = docType.getInvoiceType() == InvoiceType.INVOICE ? "trn-invoice" : "trn-creditnote";
                files.add(folder + "/" + docTypeFolder + "/schematron/PINT-UBL-validation-preprocessed.sch");
                files.add(folder + "/" + docTypeFolder + "/schematron/PINT-jurisdiction-aligned-rules.sch");
                break;

            case GST_INVOICENOW:
                files.add(folder + "/schematron/non_peppol_doc_validation.sch");
                break;
        }

        return files;
    }

    private void addOrderingSchematronFiles(List<String> files, String folder, String actualDocType, String customizationId, String profileId) {
        boolean isAdvancedOrdering = (customizationId != null && customizationId.contains("order_response_advanced")) ||
                (profileId != null && profileId.contains("advanced_ordering"));

        if (isAdvancedOrdering) {
            log.info("Document declares advanced_ordering profile, using advanced ordering schematrons");
            addAdvancedOrderingSchematronFiles(files, folder, actualDocType);
            return;
        }

        switch (actualDocType) {
            case "Order":
                files.add(folder + "/schematron/PEPPOLBIS-T01.sch");
                break;
            case "OrderResponse":
            case "OrderResponseSimple":
                files.add(folder + "/schematron/PEPPOLBIS-T76.sch");
                break;
            default:
                log.warn("Unknown ordering document type: {}, applying all schematrons", actualDocType);
                files.add(folder + "/schematron/PEPPOLBIS-T01.sch");
                files.add(folder + "/schematron/PEPPOLBIS-T76.sch");
                break;
        }
    }

    private void addAdvancedOrderingSchematronFiles(List<String> files, String folder, String actualDocType) {
        switch (actualDocType) {
            case "Order":
                files.add(folder + "/schematron/PEPPOLBIS-T01.sch");
                break;
            case "OrderChange":
                files.add(folder + "/schematron/PEPPOLBIS-T114.sch");
                break;
            case "OrderCancellation":
                files.add(folder + "/schematron/PEPPOLBIS-T115.sch");
                break;
            case "OrderResponse":
                log.info("OrderResponse in advanced ordering - using T76");
                files.add(folder + "/schematron/PEPPOLBIS-T76.sch");
                break;
            default:
                log.warn("Unknown advanced ordering document type: {}, applying order-related schematrons", actualDocType);
                files.add(folder + "/schematron/PEPPOLBIS-T01.sch");
                files.add(folder + "/schematron/PEPPOLBIS-T114.sch");
                files.add(folder + "/schematron/PEPPOLBIS-T115.sch");
                break;
        }
    }

    private void addOrderAgreementSchematronFiles(List<String> files, String folder, String actualDocType, String customizationId) {
        switch (actualDocType) {
            case "Order":
                files.add(folder + "/schematron/PEPPOLBIS-T110.sch");
                break;
            case "OrderResponse":
                if (customizationId != null && customizationId.contains("order_agreement:3")) {
                    log.info("OrderResponse with order_agreement customization - using T110");
                    files.add(folder + "/schematron/PEPPOLBIS-T110.sch");
                } else if (customizationId != null && customizationId.contains("order_response_advanced:3")) {
                    log.info("OrderResponse with order_response_advanced customization - using T116");
                    files.add(folder + "/schematron/PEPPOLBIS-T116.sch");
                } else {
                    log.info("OrderResponse in order_agreement context - defaulting to T116");
                    files.add(folder + "/schematron/PEPPOLBIS-T116.sch");
                }
                break;
            default:
                log.warn("Unknown order agreement document type: {}, applying all schematrons", actualDocType);
                files.add(folder + "/schematron/PEPPOLBIS-T110.sch");
                files.add(folder + "/schematron/PEPPOLBIS-T116.sch");
                break;
        }
    }

    private ValidationError.ErrorSeverity determineSeverity(String flag) {
        if (flag == null) {
            return ValidationError.ErrorSeverity.ERROR;
        }

        switch (flag.toLowerCase()) {
            case "warning":
            case "warn":
                return ValidationError.ErrorSeverity.WARNING;
            case "info":
            case "information":
                return ValidationError.ErrorSeverity.INFO;
            default:
                return ValidationError.ErrorSeverity.ERROR;
        }
    }

    private ValidationError.ErrorCategory determineCategory(String errorId, String schematronPath) {
        if (errorId == null) {
            return ValidationError.ErrorCategory.PEPPOL_RULES;
        }

        if (errorId.startsWith("PINT-")) {
            return ValidationError.ErrorCategory.SINGAPORE_RULES;
        }

        if (errorId.startsWith("SG-") || schematronPath.contains("SG-")) {
            return ValidationError.ErrorCategory.SINGAPORE_RULES;
        }

        if (errorId.contains("GST") || schematronPath.contains("gst-invoicenow")) {
            return ValidationError.ErrorCategory.GST_VALIDATION;
        }

        if (errorId.startsWith("BR-")) {
            return ValidationError.ErrorCategory.PEPPOL_RULES;
        }

        return ValidationError.ErrorCategory.PEPPOL_RULES;
    }

    private String documentToString(Document doc) {
        try {
            TransformerFactory tf = TransformerFactory.newInstance();
            Transformer transformer = tf.newTransformer();
            StringWriter writer = new StringWriter();
            transformer.transform(new DOMSource(doc), new StreamResult(writer));
            return writer.toString();
        } catch (Exception e) {
            log.error("Error converting document to string", e);
            return null;
        }
    }
}