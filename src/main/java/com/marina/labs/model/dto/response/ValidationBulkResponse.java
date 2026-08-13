package com.marina.labs.model.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
@Schema(description = "Aggregate result of validating a ZIP archive of invoices/documents.")
public class ValidationBulkResponse {

    @Schema(description = "Number of files found inside the archive.", example = "12")
    private int totalFiles;

    @Schema(description = "Number of files that were actually run through validation.", example = "12")
    private int processedFiles;

    @Schema(description = "Number of processed files that passed validation.", example = "10")
    private int validFiles;

    @Schema(description = "Number of processed files that failed validation.", example = "2")
    private int invalidFiles;

    @Schema(description = "Number of files skipped, e.g. non-XML entries in the archive.", example = "0")
    private int skippedFiles;

    @Schema(description = "Number of files that raised an unexpected error while processing.", example = "0")
    private int errorFiles;

    @Schema(description = "Total server-side processing time for the whole archive, in milliseconds.", example = "1840")
    private long totalProcessingTimeMs;

    @Schema(description = "Per-file validation results, in the order they were processed.")
    private List<ValidationApiResponse> results;
}
