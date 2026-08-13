package com.marina.labs.model.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(
        name = "anonymous_validations",
        indexes = {
                @Index(name = "idx_ip_date", columnList = "ip_address, validation_date"),
                @Index(name = "idx_validation_date", columnList = "validation_date")
        }
)
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AnonymousValidation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "ip_address", nullable = false, length = 45)
    private String ipAddress;

    @CreationTimestamp
    @Column(name = "validation_date", nullable = false)
    private LocalDate validationDate;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "filename")
    private String filename;

    @Column(name = "document_type", length = 50)
    private String documentType;

    @Column(name = "result", length = 20)
    private String result;

}