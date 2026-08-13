package com.marina.labs.repository;

import com.marina.labs.model.entity.User;
import com.marina.labs.model.entity.ValidationRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ValidationRequestRepository extends JpaRepository<ValidationRequest, UUID> {

    Optional<ValidationRequest> findByIdAndUser(UUID id, User user);

    Optional<ValidationRequest> findByCorrelationIdAndUser(String correlationId, User user);

    Page<ValidationRequest> findByUserAndCreatedAtAfter(User user, LocalDateTime startDate, Pageable pageable);

    List<ValidationRequest> findByUserAndCreatedAtAfter(User user, LocalDateTime startDate);

    Page<ValidationRequest> findByUserAndCreatedAtAfterAndResult(
            User user,
            LocalDateTime startDate,
            ValidationRequest.ValidationResult result,
            Pageable pageable
    );

    Page<ValidationRequest> findByUserAndCreatedAtAfterAndCorrelationIdContainingIgnoreCase(
            User user,
            LocalDateTime startDate,
            String correlationId,
            Pageable pageable
    );

    Page<ValidationRequest> findByUserAndCreatedAtAfterAndResultAndCorrelationIdContainingIgnoreCase(
            User user,
            LocalDateTime startDate,
            ValidationRequest.ValidationResult result,
            String correlationId,
            Pageable pageable
    );

    long countByUserAndCreatedAtAfterAndResult(
            User user,
            LocalDateTime startDate,
            ValidationRequest.ValidationResult result
    );

    long countByUserAndCreatedAtAfterAndResultAndCorrelationIdContainingIgnoreCase(
            User user,
            LocalDateTime startDate,
            ValidationRequest.ValidationResult result,
            String correlationId
    );

    @Query("SELECT v.result AS result, COUNT(v) AS total FROM ValidationRequest v " +
            "WHERE v.user = :user AND v.createdAt > :startDate GROUP BY v.result")
    List<ValidationResultCount> countGroupedByResult(@Param("user") User user, @Param("startDate") LocalDateTime startDate);

    @Query("SELECT v.result AS result, COUNT(v) AS total FROM ValidationRequest v " +
            "WHERE v.user = :user AND v.createdAt > :startDate " +
            "AND LOWER(v.correlationId) LIKE LOWER(CONCAT('%', :search, '%')) GROUP BY v.result")
    List<ValidationResultCount> countGroupedByResultAndSearch(@Param("user") User user, @Param("startDate") LocalDateTime startDate, @Param("search") String search);

    interface ValidationResultCount {
        ValidationRequest.ValidationResult getResult();
        long getTotal();
    }
}