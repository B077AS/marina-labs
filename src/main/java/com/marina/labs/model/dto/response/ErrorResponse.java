package com.marina.labs.model.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Standard error shape returned by every Service API endpoint on failure.")
public class ErrorResponse {

    @Schema(description = "Human-readable explanation of what went wrong.", example = "Only XML files are supported")
    private String message;

    @Schema(description = "The HTTP status reason phrase.", example = "Bad Request")
    private String error;

    @Schema(description = "The HTTP status code, duplicated in the body for convenience.", example = "400")
    private Integer status;

    @Builder.Default
    @Schema(description = "When the error occurred, in the server's local time.", example = "2026-08-12T09:41:00")
    private LocalDateTime timestamp = LocalDateTime.now();

    public static ResponseEntity<ErrorResponse> of(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(
                ErrorResponse.builder()
                        .status(status.value())
                        .error(status.getReasonPhrase())
                        .message(message)
                        .build()
        );
    }
}
