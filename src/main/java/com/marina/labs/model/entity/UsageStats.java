package com.marina.labs.model.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Table(name = "usage_stats")
public class UsageStats {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @OneToOne
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "validations_used")
    private Integer validationsUsed = 0;

    @Column(name = "conversions_used")
    private Integer conversionsUsed = 0;

    @Column(name = "last_reset_at")
    private LocalDateTime lastResetAt;

    public void resetUsage() {
        this.validationsUsed = 0;
        this.conversionsUsed = 0;
        this.lastResetAt = LocalDateTime.now();
    }
}
