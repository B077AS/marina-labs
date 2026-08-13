package com.marina.labs.service;

import com.github.jhonnymertz.wkhtmltopdf.wrapper.Pdf;
import com.github.jhonnymertz.wkhtmltopdf.wrapper.configurations.WrapperConfig;
import com.github.jhonnymertz.wkhtmltopdf.wrapper.params.Param;
import com.marina.labs.model.dto.summary.DocumentTypeSummary;
import com.marina.labs.utils.DocumentTypeDetector;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class PdfGenerationService {

    private final DocumentTypeDetector documentTypeDetector;

    @Value("${wkhtmltopdf.command:wkhtmltopdf}")
    private String wkhtmltopdfCommand;

    private WrapperConfig wrapperConfig;

    @PostConstruct
    public void init() {
        try {
            String executablePath = findWkhtmltopdf();
            wrapperConfig = new WrapperConfig(executablePath);
            log.info("wkhtmltopdf initialized successfully at: {}", executablePath);
        } catch (Exception e) {
            log.error("wkhtmltopdf not found. PDF generation will fail.", e);
            throw new RuntimeException("wkhtmltopdf executable not found", e);
        }
    }

    private String findWkhtmltopdf() throws IOException {
        if (isExecutableAvailable(wkhtmltopdfCommand)) {
            return wkhtmltopdfCommand;
        }

        if (isExecutableAvailable("wkhtmltopdf")) {
            return "wkhtmltopdf";
        }

        throw new IOException("wkhtmltopdf executable not found");
    }

    private boolean isExecutableAvailable(String command) {
        try {
            Process process = Runtime.getRuntime().exec(new String[]{command, "--version"});
            process.waitFor();
            return process.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    public byte[] generatePdf(byte[] xmlContent) throws Exception {
        DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
        dbFactory.setNamespaceAware(true);
        dbFactory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        dbFactory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        dbFactory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);

        DocumentBuilder dBuilder = dbFactory.newDocumentBuilder();

        dBuilder.setEntityResolver((publicId, systemId) -> {
            log.debug("Blocking external entity: publicId={}, systemId={}", publicId, systemId);
            return new org.xml.sax.InputSource(new StringReader(""));
        });

        org.w3c.dom.Document document = dBuilder.parse(new ByteArrayInputStream(xmlContent));

        DocumentTypeSummary docType = documentTypeDetector.detectDocumentType(document);

        return generatePdf(document, docType);
    }

    public byte[] generatePdf(org.w3c.dom.Document document, DocumentTypeSummary docType) throws Exception {
        log.info("Starting PDF generation from XML using wkhtmltopdf");
        log.info("Using document type: {} - {}", docType.getDocumentProfile(), docType.getInvoiceType());

        String stylesheetPath = getStylesheetPath(docType);
        log.info("Using stylesheet: {}", stylesheetPath);

        String htmlOutput = transformToHtml(document, stylesheetPath);

        return convertHtmlToPdf(htmlOutput, "Landscape");
    }

    public byte[] generatePdfFromHtml(String html) throws Exception {
        return convertHtmlToPdf(html, "Portrait");
    }

    private String transformToHtml(org.w3c.dom.Document xmlDocument, String stylesheetPath) throws Exception {
        TransformerFactory factory = TransformerFactory.newInstance();

        factory.setURIResolver(new StylesheetURIResolver());
        factory.setErrorListener(new ErrorListener() {
            @Override
            public void warning(TransformerException exception) {
                String message = exception.getMessage();
                if (message.contains("Ambiguous rule match") &&
                        message.contains("CommodityClassification")) {
                    log.debug("Known XSLT ambiguity (non-critical): CommodityClassification rule match");
                } else if (!message.contains("Ambiguous rule match")) {
                    log.warn("XSLT Warning: {}", message);
                }
            }

            @Override
            public void error(TransformerException exception) throws TransformerException {
                log.error("XSLT Error: {}", exception.getMessage());
                throw exception;
            }

            @Override
            public void fatalError(TransformerException exception) throws TransformerException {
                log.error("XSLT Fatal Error: {}", exception.getMessage());
                throw exception;
            }
        });

        ClassPathResource stylesheetResource = new ClassPathResource("stylesheets/" + stylesheetPath);
        Source xslt = new StreamSource(stylesheetResource.getInputStream(), stylesheetResource.getURL().toString());

        Transformer transformer = factory.newTransformer(xslt);

        StringWriter writer = new StringWriter();
        transformer.transform(new DOMSource(xmlDocument), new StreamResult(writer));

        String htmlOutput = writer.toString();

        htmlOutput = htmlOutput.replaceAll("<!DOCTYPE[^>]*>", "");
        htmlOutput = cleanupLeakedMetadata(htmlOutput);

        return htmlOutput;
    }


    private String cleanupLeakedMetadata(String html) {
        html = html.replaceAll("(?s)^[^<]*(?=<(?:html|!DOCTYPE|HTML))", "");
        html = html.replaceAll("(?s)^(.*?)(<(?:!DOCTYPE|html|HTML)[^>]*>)", "$2");
        return html;
    }

    private byte[] convertHtmlToPdf(String html, String orientation) throws Exception {
        log.debug("Converting HTML to PDF using wkhtmltopdf");

        Pdf pdf = new Pdf(wrapperConfig);
        pdf.addPageFromString(html);

        configurePdfParameters(pdf, orientation);

        byte[] pdfBytes = pdf.getPDF();

        log.info("PDF generation completed successfully");
        return pdfBytes;
    }

    private void configurePdfParameters(Pdf pdf, String orientation) {
        pdf.addParam(new Param("--page-size", "A4"));
        pdf.addParam(new Param("--orientation", orientation));
        log.debug("Using {} orientation", orientation);

        pdf.addParam(new Param("--encoding", "UTF-8"));
        pdf.addParam(new Param("--enable-local-file-access"));
        pdf.addParam(new Param("--image-quality", "94"));
        pdf.addParam(new Param("--disable-smart-shrinking"));
        pdf.addParam(new Param("--print-media-type"));
        pdf.addParam(new Param("--dpi", "300"));
        pdf.addParam(new Param("--no-stop-slow-scripts"));
    }

    private String getStylesheetPath(DocumentTypeSummary docType) {
        String folder = docType.getResourceFolder();

        switch (docType.getDocumentProfile()) {
            case SG_PEPPOL_BIS_BILLING_3_0:
                return folder + "/Stylesheet_BIS-BILLING-3_Invoice+CreditNote.xsl";

            case PINT_SG_BILLING:
                return folder + "/Stylesheet_BIS-BILLING-3_Invoice+CreditNote.xsl";

            case GST_INVOICENOW:
                log.info("GST InvoiceNow document - using BIS Billing stylesheet");
                return "sg-peppol-bis-billing-3.0/Stylesheet_BIS-BILLING-3_Invoice+CreditNote.xsl";

            case SG_PEPPOL_BIS_INVOICE_RESPONSE_3:
                return folder + "/Stylesheet_BIS-InvoiceResponse.xsl";

            case SG_PEPPOL_BIS_ORDER_AGREEMENT_3:
                return folder + "/Stylesheet_BIS-OrderResponse.xsl";

            case SG_PEPPOL_BIS_ORDER_ONLY_3:
            case SG_PEPPOL_BIS_ORDERING_3:
            case SG_PEPPOL_BIS_ADVANCED_ORDERING_3:
            case SG_BIS_ORDER_BALANCE_1_0:
                return folder + "/Stylesheet_BIS-Order.xsl";

            default:
                throw new IllegalArgumentException("No stylesheet available for document type: " + docType.getDocumentProfile());
        }
    }

    private static class StylesheetURIResolver implements URIResolver {
        @Override
        public Source resolve(String href, String base) throws TransformerException {
            try {
                log.debug("Resolving stylesheet URI: {} with base: {}", href, base);

                String cleanHref = href.replaceAll("^\\.\\./", "");

                if (base != null && !base.isEmpty()) {
                    try {
                        String basePath = base;
                        if (basePath.startsWith("file:")) {
                            basePath = basePath.substring(5);
                        }
                        if (basePath.startsWith("jar:file:")) {
                            int jarSeparator = basePath.indexOf("!");
                            if (jarSeparator > 0) {
                                basePath = basePath.substring(jarSeparator + 1);
                            }
                        }

                        int lastSlash = basePath.lastIndexOf('/');
                        if (lastSlash > 0) {
                            String parentDir = basePath.substring(0, lastSlash);
                            int stylesheetsIndex = parentDir.indexOf("stylesheets/");

                            if (stylesheetsIndex >= 0) {
                                String folder = parentDir.substring(stylesheetsIndex + "stylesheets/".length());
                                String relativePath = "stylesheets/" + folder + "/" + cleanHref;

                                ClassPathResource resource = new ClassPathResource(relativePath);
                                if (resource.exists()) {
                                    log.debug("Found stylesheet at: {}", relativePath);
                                    return new StreamSource(resource.getInputStream(), resource.getURL().toString());
                                }
                            }
                        }
                    } catch (Exception e) {
                        log.debug("Could not resolve relative to base: {}", e.getMessage());
                    }
                }

                String resourcePath = "stylesheets/" + cleanHref;
                ClassPathResource resource = new ClassPathResource(resourcePath);

                if (resource.exists()) {
                    log.debug("Found stylesheet at: {}", resourcePath);
                    return new StreamSource(resource.getInputStream(), resource.getURL().toString());
                }

                resource = new ClassPathResource("stylesheets/" + href);
                if (resource.exists()) {
                    log.debug("Found stylesheet with original href: stylesheets/{}", href);
                    return new StreamSource(resource.getInputStream(), resource.getURL().toString());
                }

                log.warn("Stylesheet resource not found: {}", resourcePath);
                return null;
            } catch (Exception e) {
                log.error("Error resolving stylesheet URI: {}", href, e);
                throw new TransformerException("Failed to resolve URI: " + href, e);
            }
        }
    }
}