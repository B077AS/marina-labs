package com.marina.labs.controller.api;

import com.marina.labs.model.dto.response.ErrorResponse;
import com.marina.labs.security.CustomUserDetails;
import com.marina.labs.security.SecurityUtil;
import com.marina.labs.service.PdfConversionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
public class PdfGenerationController implements PdfGenerationApi {

    private final PdfConversionService pdfConversionService;
    private final SecurityUtil securityUtil;

    @Override
    public ResponseEntity<?> generatePdf(MultipartFile file, CustomUserDetails principal) {
        try {
            byte[] pdfContent = pdfConversionService.convertToPdf(file, securityUtil.getCurrentUser(principal));

            String originalFilename = file.getOriginalFilename();
            String pdfFilename = originalFilename != null
                    ? originalFilename.replaceAll("\\.(xml|XML)$", ".pdf")
                    : "document.pdf";

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentDispositionFormData("attachment", pdfFilename);
            headers.setContentLength(pdfContent.length);

            return ResponseEntity.ok()
                    .headers(headers)
                    .body(pdfContent);

        } catch (IllegalStateException e) {
            return ErrorResponse.of(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
        } catch (Exception e) {
            return ErrorResponse.of(HttpStatus.BAD_REQUEST, "PDF generation failed: " + e.getMessage());
        }
    }
}
