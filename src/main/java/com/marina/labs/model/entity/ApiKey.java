package com.marina.labs.model.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "api_keys", indexes = {
        @Index(name = "idx_api_keys_user_id", columnList = "user_id"),
        @Index(name = "idx_api_keys_key_id", columnList = "key_id"),
        @Index(name = "idx_api_keys_is_active", columnList = "is_active")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApiKey {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "key_name", length = 100)
    private String keyName;

    @Column(name = "key_id", unique = true, nullable = false, length = 36)
    private String keyId;

    @Transient
    private String plainTextKey;

    @Column(name = "key_prefix", nullable = false, length = 50)
    private String keyPrefix;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "last_used_at")
    private LocalDateTime lastUsedAt;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    @Transient
    public boolean isValid() {
        return isActive != null && isActive;
    }

    public void revoke() {
        this.isActive = false;
    }

    public void updateLastUsed() {
        this.lastUsedAt = LocalDateTime.now();
    }
}