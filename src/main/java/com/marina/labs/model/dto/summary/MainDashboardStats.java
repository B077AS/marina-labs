package com.marina.labs.model.dto.summary;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class MainDashboardStats {
    private int validationsThisMonth;
    private int successfulValidations;
    private int successRate;
    private int conversionsThisMonth;
    private int activeServiceKeys;
    private int totalActiveKeys;
    private int avgProcessingTimeMs;
}
