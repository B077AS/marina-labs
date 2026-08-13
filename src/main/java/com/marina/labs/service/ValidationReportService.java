package com.marina.labs.service;

import com.marina.labs.model.dto.response.ValidationDetailResponse;
import com.marina.labs.model.entity.ValidationRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ValidationReportService {

    private static final DateTimeFormatter GENERATED_AT_FORMATTER =
            DateTimeFormatter.ofPattern("MMM dd, yyyy 'at' HH:mm");

    private final SpringTemplateEngine templateEngine;
    private final PdfGenerationService pdfGenerationService;

    public byte[] generateReportPdf(ValidationRequest validation) throws Exception {
        Context context = new Context();
        context.setVariable("validation", ValidationDetailResponse.from(validation));
        context.setVariable("logLines", classifyLog(validation.getValidationLog()));
        context.setVariable("generatedAt", LocalDateTime.now().format(GENERATED_AT_FORMATTER));

        String html = templateEngine.process("reports/validation-report", context);
        return pdfGenerationService.generatePdfFromHtml(html);
    }

    private List<LogLine> classifyLog(String log) {
        if (log == null || log.isBlank()) {
            return List.of();
        }
        return Arrays.stream(log.split("\n"))
                .map(line -> new LogLine(line, classifyLine(line)))
                .toList();
    }

    private String classifyLine(String line) {
        if (line.contains("ERROR") || line.contains("INVALID")) return "log-error";
        if (line.contains("WARNING")) return "log-warning";
        if (line.contains("SUCCESS") || line.contains("VALID") || line.contains("passed")) return "log-success";
        if (line.contains("Starting") || line.contains("completed")) return "log-info";
        return "";
    }

    public record LogLine(String text, String cssClass) {
    }
}
