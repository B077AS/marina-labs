package com.marina.labs.model.entity;

import com.marina.labs.model.enums.DocumentProfile;
import com.marina.labs.model.enums.InvoiceType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(
        name = "validation_requests",
        indexes = {
                @Index(name = "idx_correlation_id", columnList = "correlation_id"),
                @Index(name = "idx_user_created", columnList = "user_id, created_at")
        },
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_user_correlation_id", columnNames = {"user_id", "correlation_id"})
        }
)
@Data
@ToString(exclude = "user")
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ValidationRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @Column(name = "correlation_id", length = 100)
    private String correlationId;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "invoice_type")
    private InvoiceType invoiceType;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_profile")
    private DocumentProfile documentProfile;

    @Enumerated(EnumType.STRING)
    @Column(name = "validation_result", nullable = false)
    private ValidationResult result;

    @Column(name = "processing_time_ms")
    private Integer processingTimeMs;

    @Column(name = "file_name")
    private String fileName;

    @Column(name = "file_size_bytes")
    private Long fileSizeBytes;

    @Column(name = "error_count", nullable = false)
    @Builder.Default
    private Integer errorCount = 0;

    @Column(name = "warning_count", nullable = false)
    @Builder.Default
    private Integer warningCount = 0;

    @Column(name = "validation_log", columnDefinition = "TEXT")
    private String validationLog;

    @OneToMany(mappedBy = "validationRequest", cascade = CascadeType.ALL)
    private List<ValidationError> errors;

    @Transient
    @Builder.Default
    private transient List<String> logEntries = new ArrayList<>();

    public void addLogEntry(String entry) {
        if (logEntries == null) {
            logEntries = new ArrayList<>();
        }
        logEntries.add(String.format("[%s] %s", LocalDateTime.now().toString(), entry));
    }

    public void finalizeLog() {
        if (logEntries != null && !logEntries.isEmpty()) {
            this.validationLog = String.join("\n", logEntries);
        }
    }

    public enum ValidationResult {
        VALID,
        INVALID,
        ERROR
    }
}