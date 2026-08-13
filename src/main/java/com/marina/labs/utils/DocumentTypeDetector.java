package com.marina.labs.utils;

import com.marina.labs.model.dto.summary.DocumentTypeSummary;
import com.marina.labs.model.enums.DocumentProfile;
import com.marina.labs.model.enums.InvoiceType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;

@Slf4j
@Component
public class DocumentTypeDetector {

    private final XPath xpath = XPathFactory.newInstance().newXPath();

    public DocumentTypeSummary detectDocumentType(Document document) throws Exception {
        Element root = document.getDocumentElement();
        String rootElementName = root.getLocalName();
        String namespace = root.getNamespaceURI();

        log.info("Root element: {}, Namespace: {}", rootElementName, namespace);

        // Handle StandardBusinessDocument wrapper
        if ("StandardBusinessDocument".equals(rootElementName)) {
            log.info("Detected StandardBusinessDocument - unwrapping to find actual document type");
            return handleStandardBusinessDocument(document);
        }

        // Check for customization ID to determine specific BIS type
        String customizationId = getElementValue(document, "//*[local-name()='CustomizationID']/text()");

        String profileId = getElementValue(document, "//*[local-name()='ProfileID']/text()");

        log.info("CustomizationID: {}, ProfileID: {}", customizationId, profileId);

        // Detect document type based on root element and IDs
        return detectFromRootAndIds(rootElementName, customizationId, profileId);
    }

    private DocumentTypeSummary handleStandardBusinessDocument(Document document) {
        try {
            // Look for various document types inside StandardBusinessDocument
            NodeList invoices = document.getElementsByTagNameNS("*", "Invoice");
            NodeList creditNotes = document.getElementsByTagNameNS("*", "CreditNote");
            NodeList orders = document.getElementsByTagNameNS("*", "Order");
            NodeList orderResponses = document.getElementsByTagNameNS("*", "OrderResponse");
            NodeList orderChanges = document.getElementsByTagNameNS("*", "OrderChange");
            NodeList orderCancellations = document.getElementsByTagNameNS("*", "OrderCancellation");
            NodeList applicationResponses = document.getElementsByTagNameNS("*", "ApplicationResponse");

            String customizationId = getElementValue(document, "//*[local-name()='CustomizationID']/text()");
            String profileId = getElementValue(document, "//*[local-name()='ProfileID']/text()");

            log.info("Inside StandardBusinessDocument - CustomizationID: {}, ProfileID: {}", customizationId, profileId);

            // Handle Invoice - delegate to detectFromRootAndIds for proper classification
            if (invoices.getLength() > 0) {
                log.info("Found Invoice inside StandardBusinessDocument");
                return detectFromRootAndIds("Invoice", customizationId, profileId);
            }

            // Handle CreditNote - delegate to detectFromRootAndIds for proper classification
            if (creditNotes.getLength() > 0) {
                log.info("Found CreditNote inside StandardBusinessDocument");
                return detectFromRootAndIds("CreditNote", customizationId, profileId);
            }

            // Handle Order
            if (orders.getLength() > 0) {
                log.info("Found Order inside StandardBusinessDocument");
                return detectFromRootAndIds("Order", customizationId, profileId);
            }

            // Handle OrderResponse
            if (orderResponses.getLength() > 0) {
                log.info("Found OrderResponse inside StandardBusinessDocument");
                return detectFromRootAndIds("OrderResponse", customizationId, profileId);
            }

            // Handle OrderChange
            if (orderChanges.getLength() > 0) {
                log.info("Found OrderChange inside StandardBusinessDocument");
                return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ADVANCED_ORDERING_3, InvoiceType.ORDER_CHANGE, "additional-bis-documents");
            }

            // Handle OrderCancellation
            if (orderCancellations.getLength() > 0) {
                log.info("Found OrderCancellation inside StandardBusinessDocument");
                return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ADVANCED_ORDERING_3, InvoiceType.ORDER_CANCELLATION, "additional-bis-documents");
            }

            // Handle ApplicationResponse
            if (applicationResponses.getLength() > 0) {
                log.info("Found ApplicationResponse inside StandardBusinessDocument");
                return detectFromRootAndIds("ApplicationResponse", customizationId, profileId);
            }

            throw new IllegalArgumentException("StandardBusinessDocument does not contain a recognized document type");
        } catch (Exception e) {
            log.error("Error processing StandardBusinessDocument", e);
            throw new IllegalArgumentException("Unable to process StandardBusinessDocument: " + e.getMessage());
        }
    }

    private DocumentTypeSummary detectFromRootAndIds(String rootElement, String customizationId, String profileId) {
        // Handle Invoice and CreditNote with improved detection logic
        if ("Invoice".equals(rootElement) || "CreditNote".equals(rootElement)) {
            InvoiceType invoiceType = "Invoice".equals(rootElement) ? InvoiceType.INVOICE : InvoiceType.CREDIT_NOTE;

            // Check for LocalTaxInvoice FIRST - These are ALWAYS GST InvoiceNow
            // Works for both BIS and PINT formats
            if (customizationId != null && customizationId.contains("LocalTaxInvoice")) {
                log.info("Detected LocalTaxInvoice - using GST InvoiceNow validation");
                return new DocumentTypeSummary(DocumentProfile.GST_INVOICENOW,
                        invoiceType, "gst-invoicenow");
            }

            // Check ProfileID for Payables - These are Purchase documents (Solution-Extracted)
            // Even if they don't have LocalTaxInvoice, Payables profile suggests purchase submission
            if (profileId != null &&
                    (profileId.toLowerCase().contains("payable") ||
                            profileId.equals("urn:fdc:peppol.eu:2017:poacc:payables:01:1.0") ||
                            profileId.equals("urn:peppol:bis:Payables"))) {
                log.info("Detected Payables profile - using GST InvoiceNow validation");
                return new DocumentTypeSummary(DocumentProfile.GST_INVOICENOW,
                        invoiceType, "gst-invoicenow");
            }

            // Check for PINT - Standard Peppol delivery (Type 1A)
            if (customizationId != null &&
                    customizationId.equals("urn:peppol:pint:billing-1@sg-1")) {
                log.info("Detected PINT standard - using PINT validation");
                return new DocumentTypeSummary(DocumentProfile.PINT_SG_BILLING,
                        invoiceType, "pint-sg-billing");
            }

            // Standard Peppol BIS Billing
            if (customizationId != null &&
                    customizationId.contains("urn:cen.eu:en16931:2017")) {
                return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_BILLING_3_0,
                        invoiceType, "sg-peppol-bis-billing-3.0");
            }

            // Default
            return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_BILLING_3_0,
                    invoiceType, "sg-peppol-bis-billing-3.0");
        }

        // Order documents
        if ("Order".equals(rootElement)) {
            // Check for SG BIS Order Balance FIRST (before other order types)
            if (customizationId != null && customizationId.contains("order_balance")) {
                log.info("Detected SG BIS Order Balance document");
                return new DocumentTypeSummary(DocumentProfile.SG_BIS_ORDER_BALANCE_1_0, InvoiceType.ORDER, "sg-bis-order-balance");
            }

            if (profileId != null && profileId.contains("order_balance")) {
                log.info("Detected SG BIS Order Balance document via ProfileID");
                return new DocumentTypeSummary(DocumentProfile.SG_BIS_ORDER_BALANCE_1_0, InvoiceType.ORDER, "sg-bis-order-balance");
            }

            // Then check for other order types
            if (profileId != null) {
                if (profileId.contains("urn:fdc:peppol.eu:poacc:bis:ordering:3")) {
                    return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ORDERING_3, InvoiceType.ORDER, "additional-bis-documents");
                }
                if (profileId.contains("urn:fdc:peppol.eu:poacc:bis:advanced_ordering:3")) {
                    return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ADVANCED_ORDERING_3, InvoiceType.ORDER, "additional-bis-documents");
                }
                if (profileId.contains("urn:fdc:peppol.eu:poacc:bis:order_only:3")) {
                    return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ORDER_ONLY_3, InvoiceType.ORDER, "additional-bis-documents");
                }
                if (profileId.contains("urn:fdc:peppol.eu:poacc:bis:order_agreement:3")) {
                    return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ORDER_AGREEMENT_3, InvoiceType.ORDER, "additional-bis-documents");
                }
            }

            // Default to order_only if no specific profile found
            return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ORDER_ONLY_3, InvoiceType.ORDER, "additional-bis-documents");
        }

        // Order Response / Application Response (Invoice Response)
        if ("ApplicationResponse".equals(rootElement)) {
            if (profileId != null && profileId.contains("urn:fdc:peppol.eu:poacc:bis:invoice_response:3")) {
                return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_INVOICE_RESPONSE_3, InvoiceType.APPLICATION_RESPONSE, "additional-bis-documents");
            }
            return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_INVOICE_RESPONSE_3, InvoiceType.APPLICATION_RESPONSE, "additional-bis-documents");
        }

        // OrderResponse - Check based on CustomizationID
        if ("OrderResponse".equals(rootElement)) {
            // Check CustomizationID for order_response_advanced (Order Agreement T116)
            if (customizationId != null && customizationId.contains("order_response_advanced")) {
                log.info("OrderResponse detected with order_response_advanced - using ORDER_AGREEMENT (T116)");
                return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ORDER_AGREEMENT_3, InvoiceType.ORDER_RESPONSE, "additional-bis-documents");
            }

            // Check if ProfileID explicitly states order_agreement
            if (profileId != null && profileId.contains("order_agreement")) {
                log.info("OrderResponse detected with order_agreement profile");
                return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ORDER_AGREEMENT_3, InvoiceType.ORDER_RESPONSE, "additional-bis-documents");
            }

            // Check if ProfileID indicates advanced_ordering (but OrderResponse shouldn't be here)
            if (profileId != null && profileId.contains("advanced_ordering")) {
                log.warn("OrderResponse with advanced_ordering ProfileID is unusual. Advanced Ordering profile typically doesn't include OrderResponse. Treating as regular ordering (T76).");
                return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ORDERING_3, InvoiceType.ORDER_RESPONSE, "additional-bis-documents");
            }

            // Default to regular ordering (T76)
            log.info("OrderResponse detected with regular ordering profile");
            return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ORDERING_3, InvoiceType.ORDER_RESPONSE, "additional-bis-documents");
        }

        // Order Change / Cancellation
        if ("OrderChange".equals(rootElement)) {
            return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ADVANCED_ORDERING_3, InvoiceType.ORDER_CHANGE, "additional-bis-documents");
        }

        if ("OrderCancellation".equals(rootElement)) {
            return new DocumentTypeSummary(DocumentProfile.SG_PEPPOL_BIS_ADVANCED_ORDERING_3, InvoiceType.ORDER_CANCELLATION, "additional-bis-documents");
        }

        // SG BIS Order Balance
        if (customizationId != null && customizationId.contains("sg:order-balance:1.0")) {
            return new DocumentTypeSummary(DocumentProfile.SG_BIS_ORDER_BALANCE_1_0, null, "sg-bis-order-balance");
        }

        // Default fallback
        throw new IllegalArgumentException("Unable to detect document type for root element: " + rootElement);
    }

    private String getElementValue(Document doc, String xpathExpr) {
        try {
            return (String) xpath.evaluate(xpathExpr, doc, XPathConstants.STRING);
        } catch (Exception e) {
            return null;
        }
    }
}