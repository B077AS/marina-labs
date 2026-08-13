package com.marina.labs.utils;

import com.marina.labs.model.dto.summary.DocumentTypeSummary;
import com.marina.labs.model.enums.InvoiceType;
import com.marina.labs.model.entity.ValidationError;
import com.marina.labs.model.entity.ValidationRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXParseException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

@Component
@Slf4j
public class XmlSchemaValidator {

    //Extracts the inner UBL document from a StandardBusinessDocument wrapper if present
    public static String extractInnerDocumentIfNeeded(String xmlContent) {
        try {
            DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
            dbFactory.setNamespaceAware(true);
            DocumentBuilder dBuilder = dbFactory.newDocumentBuilder();
            Document doc = dBuilder.parse(new ByteArrayInputStream(xmlContent.getBytes()));

            String rootElement = doc.getDocumentElement().getLocalName();

            if ("StandardBusinessDocument".equals(rootElement)) {
                String extracted = extractInnerDocument(doc);
                if (extracted != null) {
                    return extracted;
                }
            }

            return xmlContent;
        } catch (Exception e) {
            return xmlContent;
        }
    }

    public List<ValidationError> validate(String xmlContent, DocumentTypeSummary docType, ValidationRequest request) {
        List<ValidationError> errors = new ArrayList<>();

        try {
            // Parse the document first
            DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
            dbFactory.setNamespaceAware(true);
            DocumentBuilder dBuilder = dbFactory.newDocumentBuilder();
            Document doc = dBuilder.parse(new ByteArrayInputStream(xmlContent.getBytes()));

            // Check if this is a StandardBusinessDocument wrapper
            String rootElement = doc.getDocumentElement().getLocalName();
            String contentToValidate = xmlContent;

            if ("StandardBusinessDocument".equals(rootElement)) {
                log.info("Detected StandardBusinessDocument wrapper - extracting inner document for XSD validation");
                request.addLogEntry("Detected StandardBusinessDocument wrapper - extracting inner document");

                contentToValidate = extractInnerDocument(doc);
                if (contentToValidate == null) {
                    ValidationError error = ValidationError.builder()
                            .validationRequest(request)
                            .severity(ValidationError.ErrorSeverity.ERROR)
                            .category(ValidationError.ErrorCategory.XML_SCHEMA)
                            .errorCode("XSD-EXTRACTION-ERROR")
                            .message("Could not extract inner document from StandardBusinessDocument wrapper")
                            .build();
                    errors.add(error);
                    request.addLogEntry("ERROR: Could not extract inner document from StandardBusinessDocument wrapper");
                    return errors;
                }
                request.addLogEntry("Inner document extracted successfully");
            }

            // Detect actual document type from XML
            String actualDocType = detectDocumentType(contentToValidate);
            log.info("Detected document type for XSD validation: {}", actualDocType);

            String xsdPath = getXsdPath(docType, actualDocType);
            log.info("Validating against XSD: {}", xsdPath);
            request.addLogEntry(String.format("Validating against XSD: %s", xsdPath));

            SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            Schema schema = factory.newSchema(new ClassPathResource("validation/" + xsdPath).getURL());

            Validator validator = schema.newValidator();

            // Collect all errors
            List<SAXParseException> saxErrors = new ArrayList<>();
            validator.setErrorHandler(new org.xml.sax.ErrorHandler() {
                @Override
                public void warning(SAXParseException e) {
                    saxErrors.add(e);
                }

                @Override
                public void error(SAXParseException e) {
                    saxErrors.add(e);
                }

                @Override
                public void fatalError(SAXParseException e) {
                    saxErrors.add(e);
                }
            });

            validator.validate(new StreamSource(new StringReader(contentToValidate)));

            // Convert SAX errors to ValidationError entities
            for (SAXParseException saxError : saxErrors) {
                ValidationError error = ValidationError.builder()
                        .validationRequest(request)
                        .severity(ValidationError.ErrorSeverity.ERROR)
                        .category(ValidationError.ErrorCategory.XML_SCHEMA)
                        .errorCode("XSD-" + saxError.getLineNumber())
                        .message(String.format("Line %d, Column %d: %s",
                                saxError.getLineNumber(),
                                saxError.getColumnNumber(),
                                saxError.getMessage()))
                        .build();
                errors.add(error);

                request.addLogEntry(String.format("XSD Error at Line %d: %s",
                        saxError.getLineNumber(), saxError.getMessage()));
            }

            if (errors.isEmpty()) {
                log.info("XSD validation passed");
            } else {
                log.warn("XSD validation found {} errors", errors.size());
            }

        } catch (Exception e) {
            log.error("XSD validation error", e);
            request.addLogEntry(String.format("XSD validation exception: %s", e.getMessage()));

            ValidationError error = ValidationError.builder()
                    .validationRequest(request)
                    .severity(ValidationError.ErrorSeverity.ERROR)
                    .category(ValidationError.ErrorCategory.XML_SCHEMA)
                    .errorCode("XSD-VALIDATION-ERROR")
                    .message("XSD validation failed: " + e.getMessage())
                    .build();
            errors.add(error);
        }

        return errors;
    }
    /**
     * Extracts the inner UBL document from a StandardBusinessDocument wrapper
     */
    private static String extractInnerDocument(Document doc) {
        try {
            // Look for common UBL document types
            String[] documentTypes = {
                    "Invoice", "CreditNote", "Order", "OrderResponse",
                    "OrderChange", "OrderCancellation", "ApplicationResponse"
            };

            for (String docType : documentTypes) {
                NodeList nodes = doc.getElementsByTagNameNS("*", docType);
                if (nodes.getLength() > 0) {
                    Element innerDoc = (Element) nodes.item(0);
                    log.info("Extracting {} from StandardBusinessDocument", docType);

                    // Convert the inner element to XML string
                    TransformerFactory tf = TransformerFactory.newInstance();
                    Transformer transformer = tf.newTransformer();
                    StringWriter writer = new StringWriter();
                    transformer.transform(new DOMSource(innerDoc), new StreamResult(writer));
                    return writer.toString();
                }
            }

            log.error("No recognized UBL document found inside StandardBusinessDocument");
            return null;
        } catch (Exception e) {
            log.error("Error extracting inner document from StandardBusinessDocument", e);
            return null;
        }
    }

    /**
     * Detects the actual document type from the XML root element
     */
    private String detectDocumentType(String xmlContent) {
        try {
            DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
            dbFactory.setNamespaceAware(true);
            DocumentBuilder dBuilder = dbFactory.newDocumentBuilder();
            Document doc = dBuilder.parse(new ByteArrayInputStream(xmlContent.getBytes()));

            String rootElement = doc.getDocumentElement().getLocalName();
            log.debug("Root element detected: {}", rootElement);

            return rootElement;
        } catch (Exception e) {
            log.error("Error detecting document type", e);
            return "UNKNOWN";
        }
    }

    private String getXsdPath(DocumentTypeSummary docType, String actualDocType) {
        String folder = docType.getResourceFolder();

        switch (docType.getDocumentProfile()) {
            case SG_PEPPOL_BIS_BILLING_3_0:
                return getBillingXsdPath(folder, docType, actualDocType);

            case SG_PEPPOL_BIS_INVOICE_RESPONSE_3:
                return folder + "/xsd/UBL2.1/maindoc/UBL-ApplicationResponse-2.1.xsd";

            case SG_PEPPOL_BIS_ORDER_ONLY_3:
            case SG_PEPPOL_BIS_ORDERING_3:
            case SG_PEPPOL_BIS_ORDER_AGREEMENT_3:
                return getOrderingXsdPath(folder, actualDocType);

            case SG_PEPPOL_BIS_ADVANCED_ORDERING_3:
                return getAdvancedOrderingXsdPath(folder, actualDocType);

            case SG_BIS_ORDER_BALANCE_1_0:
                return getOrderBalanceXsdPath(folder, actualDocType);

            case PINT_SG_BILLING:
                return getPintBillingXsdPath(docType, actualDocType);

            case GST_INVOICENOW:
                return getGstInvoiceNowXsdPath(docType, actualDocType);

            default:
                throw new IllegalArgumentException("Unknown document category: " + docType.getDocumentProfile());
        }
    }

    private String getBillingXsdPath(String folder, DocumentTypeSummary docType, String actualDocType) {
        // First check actual document type from XML
        if ("Invoice".equals(actualDocType)) {
            return folder + "/xsd/maindoc/UBL-Invoice-2.1.xsd";
        } else if ("CreditNote".equals(actualDocType)) {
            return folder + "/xsd/maindoc/UBL-CreditNote-2.1.xsd";
        }

        // Fallback to docType configuration
        if (docType.getInvoiceType() == InvoiceType.INVOICE) {
            return folder + "/xsd/maindoc/UBL-Invoice-2.1.xsd";
        } else {
            return folder + "/xsd/maindoc/UBL-CreditNote-2.1.xsd";
        }
    }

    private String getOrderingXsdPath(String folder, String actualDocType) {
        // Order Agreement uses UBL 2.3 for OrderResponse (supports OrderChangeDocumentReference) and UBL 2.1 for Order
        switch (actualDocType) {
            case "Order":
                // T110 Order uses UBL 2.1 (no 2.3 version available)
                return folder + "/xsd/UBL2.1/maindoc/UBL-Order-2.1.xsd";
            case "OrderResponse":
                // T116 OrderResponse uses UBL 2.3 (supports OrderChangeDocumentReference)
                return folder + "/xsd/UBL2.3/maindoc/UBL-OrderResponse-2.3.xsd";
            default:
                log.warn("Unknown order agreement document type: {}, defaulting to Order", actualDocType);
                return folder + "/xsd/UBL2.1/maindoc/UBL-Order-2.1.xsd";
        }
    }

    private String getAdvancedOrderingXsdPath(String folder, String actualDocType) {
        // Handle Order, OrderChange, OrderCancellation, and OrderResponse
        switch (actualDocType) {
            case "Order":
                // Order uses UBL 2.1 schema (2.3 version doesn't exist)
                return folder + "/xsd/UBL2.1/maindoc/UBL-Order-2.1.xsd";
            case "OrderChange":
                return folder + "/xsd/UBL2.3/maindoc/UBL-OrderChange-2.3.xsd";
            case "OrderCancellation":
                return folder + "/xsd/UBL2.3/maindoc/UBL-OrderCancellation-2.3.xsd";
            case "OrderResponse":
                return folder + "/xsd/UBL2.3/maindoc/UBL-OrderResponse-2.3.xsd";
            default:
                log.warn("Unknown advanced ordering document type: {}, defaulting to Order", actualDocType);
                return folder + "/xsd/UBL2.1/maindoc/UBL-Order-2.1.xsd";
        }
    }

    private String getOrderBalanceXsdPath(String folder, String actualDocType) {
        // Order Balance uses UBL 2.1 for Order documents
        switch (actualDocType) {
            case "Order":
                return folder + "/xsd/UBL2.1/maindoc/UBL-Order-2.1.xsd";
            case "OrderResponse":
                // If Order Balance ever supports OrderResponse, use UBL 2.3
                return folder + "/xsd/UBL2.3/maindoc/UBL-OrderResponse-2.3.xsd";
            default:
                log.warn("Unknown order balance document type: {}, defaulting to Order", actualDocType);
                return folder + "/xsd/UBL2.1/maindoc/UBL-Order-2.1.xsd";
        }
    }

    private String getPintBillingXsdPath(DocumentTypeSummary docType, String actualDocType) {
        // PINT uses UBL 2.1 from sg-peppol-bis-billing-3.0
        if ("Invoice".equals(actualDocType)) {
            return "sg-peppol-bis-billing-3.0/xsd/maindoc/UBL-Invoice-2.1.xsd";
        } else if ("CreditNote".equals(actualDocType)) {
            return "sg-peppol-bis-billing-3.0/xsd/maindoc/UBL-CreditNote-2.1.xsd";
        }

        // Fallback to docType configuration
        if (docType.getInvoiceType() == InvoiceType.INVOICE) {
            return "sg-peppol-bis-billing-3.0/xsd/maindoc/UBL-Invoice-2.1.xsd";
        } else {
            return "sg-peppol-bis-billing-3.0/xsd/maindoc/UBL-CreditNote-2.1.xsd";
        }
    }

    private String getGstInvoiceNowXsdPath(DocumentTypeSummary docType, String actualDocType) {
        // Uses same UBL structure
        if ("Invoice".equals(actualDocType)) {
            return "sg-peppol-bis-billing-3.0/xsd/maindoc/UBL-Invoice-2.1.xsd";
        } else if ("CreditNote".equals(actualDocType)) {
            return "sg-peppol-bis-billing-3.0/xsd/maindoc/UBL-CreditNote-2.1.xsd";
        }

        // Fallback to docType configuration
        if (docType.getInvoiceType() == InvoiceType.INVOICE) {
            return "sg-peppol-bis-billing-3.0/xsd/maindoc/UBL-Invoice-2.1.xsd";
        } else {
            return "sg-peppol-bis-billing-3.0/xsd/maindoc/UBL-CreditNote-2.1.xsd";
        }
    }
}