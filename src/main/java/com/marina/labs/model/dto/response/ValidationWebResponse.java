package com.marina.labs.model.dto.response;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ValidationWebResponse {
    private boolean success;
    private String message;
    private ValidationDetailResponse validation;
    private String error;
}