package com.marina.labs.model.dto.summary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ValidationDashboardHeader {
    private long totalValidations;
    private long validCount;
    private long invalidCount;
    private long errorCount;
}