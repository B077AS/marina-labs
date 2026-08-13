package com.marina.labs.model.dto.summary;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class UsageInfo {
    private int validationsUsed;
    private int validationsLimit;
    private int validationsRemaining;
    private int conversionsUsed;
    private int conversionsLimit;
    private int conversionsRemaining;
    private int percentage;
    private boolean unlimited;
}