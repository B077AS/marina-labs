package com.marina.labs.model.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Table(name = "validation_errors")
public class ValidationError {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne
    @JoinColumn(name = "validation_request_id", nullable = false)
    private ValidationRequest validationRequest;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ErrorSeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ErrorCategory category;

    @Column(nullable = false)
    private String errorCode;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(columnDefinition = "TEXT")
    private String xpath;

    public enum ErrorSeverity {
        ERROR,
        WARNING,
        INFO
    }

    public enum ErrorCategory {
        XML_SCHEMA,         // Invalid XML structure
        UBL_STRUCTURE,      // Invalid UBL format
        PEPPOL_RULES,       // PEPPOL business rules
        SINGAPORE_RULES,    // PINT-SG specific
        CORNER5_RULES,      // IRAS C5 requirements
        GST_VALIDATION,     // GST number issues
        CALCULATION         // Amount mismatches
    }
}
