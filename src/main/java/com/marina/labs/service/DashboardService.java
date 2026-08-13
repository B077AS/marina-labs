package com.marina.labs.service;

import com.marina.labs.model.entity.*;
import com.marina.labs.model.dto.summary.MainDashboardStats;
import com.marina.labs.model.dto.summary.UsageInfo;
import com.marina.labs.model.dto.summary.ValidationDashboardHeader;
import com.marina.labs.model.dto.summary.ValidationRequestSummary;
import com.marina.labs.repository.ApiKeyRepository;
import com.marina.labs.repository.ValidationRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardService {

    private final ValidationRequestRepository validationRequestRepository;
    private final ApiKeyRepository apiKeyRepository;

    @Value("${app.limits.validations}")
    private int defaultValidationsLimit;

    @Value("${app.limits.pdf-conversions}")
    private int defaultPdfConversionsLimit;

    @Transactional(readOnly = true)
    public MainDashboardStats getStats(User user) {
        log.debug("Fetching dashboard stats for user: {}", user.getId());

        UsageStats usageStats = user.getUsageStats();

        int validationsThisMonth = usageStats.getValidationsUsed();
        int conversionsThisMonth = usageStats.getConversionsUsed();

        LocalDateTime periodStart = usageStats.getLastResetAt() != null
                ? usageStats.getLastResetAt()
                : usageStats.getCreatedAt();

        List<ValidationRequest> allValidations = validationRequestRepository
                .findByUserAndCreatedAtAfter(user, periodStart);

        int totalValidations = allValidations.size();

        int successfulValidations = (int) allValidations.stream()
                .filter(v -> v.getResult() == ValidationRequest.ValidationResult.VALID)
                .count();

        int successRate = totalValidations > 0
                ? (int) Math.round((double) successfulValidations / totalValidations * 100)
                : 0;

        int activeServiceKeys = apiKeyRepository.findActiveByUser(user).size();

        int avgProcessingTimeMs = (int) Math.round(allValidations.stream()
                .filter(v -> v.getProcessingTimeMs() != null)
                .mapToInt(ValidationRequest::getProcessingTimeMs)
                .average()
                .orElse(0));

        log.debug("Dashboard stats computed - validations: {}, conversions: {}, success rate: {}%, service keys: {}, avg processing time: {}ms",
                validationsThisMonth, conversionsThisMonth, successRate, activeServiceKeys, avgProcessingTimeMs);

        return MainDashboardStats.builder()
                .validationsThisMonth(validationsThisMonth)
                .successfulValidations(successfulValidations)
                .successRate(successRate)
                .conversionsThisMonth(conversionsThisMonth)
                .activeServiceKeys(activeServiceKeys)
                .totalActiveKeys(activeServiceKeys)
                .avgProcessingTimeMs(avgProcessingTimeMs)
                .build();
    }

    @Transactional(readOnly = true)
    public UsageInfo getUsageInfo(User user) {
        log.debug("Fetching usage info for user: {}", user.getId());

        UsageStats usageStats = user.getUsageStats();
        boolean unlimited = user.getRole() == User.Role.SUPER_ADMIN;

        int validationsUsed = usageStats.getValidationsUsed();
        int validationsLimit = defaultValidationsLimit;
        int validationsRemaining = unlimited ? validationsUsed : Math.max(0, validationsLimit - validationsUsed);

        int conversionsUsed = usageStats.getConversionsUsed();
        int conversionsLimit = defaultPdfConversionsLimit;
        int conversionsRemaining = unlimited ? conversionsUsed : Math.max(0, conversionsLimit - conversionsUsed);

        int percentage = unlimited || validationsLimit <= 0
                ? 0
                : Math.min(100, (int) ((double) validationsUsed / validationsLimit * 100));

        log.debug("Usage info computed - validations: {}/{}, conversions: {}/{}, unlimited: {}",
                validationsUsed, validationsLimit, conversionsUsed, conversionsLimit, unlimited);

        return UsageInfo.builder()
                .validationsUsed(validationsUsed)
                .validationsLimit(validationsLimit)
                .validationsRemaining(validationsRemaining)
                .conversionsUsed(conversionsUsed)
                .conversionsLimit(conversionsLimit)
                .conversionsRemaining(conversionsRemaining)
                .percentage(percentage)
                .unlimited(unlimited)
                .build();
    }

    @Transactional(readOnly = true)
    public Page<ValidationRequestSummary> getValidations(User user, int page, int size, int days, String result, String search) {
        LocalDateTime startDate = LocalDateTime.now().minusDays(days);
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<ValidationRequest> validations;

        if (result != null && !result.isEmpty() && search != null && !search.isEmpty()) {
            ValidationRequest.ValidationResult resultEnum = ValidationRequest.ValidationResult.valueOf(result);
            validations = validationRequestRepository.findByUserAndCreatedAtAfterAndResultAndCorrelationIdContainingIgnoreCase(
                    user, startDate, resultEnum, search, pageable);
        } else if (result != null && !result.isEmpty()) {
            ValidationRequest.ValidationResult resultEnum = ValidationRequest.ValidationResult.valueOf(result);
            validations = validationRequestRepository.findByUserAndCreatedAtAfterAndResult(
                    user, startDate, resultEnum, pageable);
        } else if (search != null && !search.isEmpty()) {
            validations = validationRequestRepository.findByUserAndCreatedAtAfterAndCorrelationIdContainingIgnoreCase(
                    user, startDate, search, pageable);
        } else {
            validations = validationRequestRepository.findByUserAndCreatedAtAfter(user, startDate, pageable);
        }

        return validations.map(ValidationRequestSummary::from);
    }

    @Transactional(readOnly = true)
    public ValidationDashboardHeader getValidationStats(User user, LocalDateTime startDate, String result, String search) {
        boolean hasSearch = search != null && !search.isEmpty();

        if (result != null && !result.isEmpty()) {
            ValidationRequest.ValidationResult resultEnum = ValidationRequest.ValidationResult.valueOf(result);
            long count = hasSearch
                    ? validationRequestRepository.countByUserAndCreatedAtAfterAndResultAndCorrelationIdContainingIgnoreCase(
                            user, startDate, resultEnum, search)
                    : validationRequestRepository.countByUserAndCreatedAtAfterAndResult(user, startDate, resultEnum);

            return ValidationDashboardHeader.builder()
                    .totalValidations(count)
                    .validCount(resultEnum == ValidationRequest.ValidationResult.VALID ? count : 0)
                    .invalidCount(resultEnum == ValidationRequest.ValidationResult.INVALID ? count : 0)
                    .errorCount(resultEnum == ValidationRequest.ValidationResult.ERROR ? count : 0)
                    .build();
        }

        List<ValidationRequestRepository.ValidationResultCount> grouped = hasSearch
                ? validationRequestRepository.countGroupedByResultAndSearch(user, startDate, search)
                : validationRequestRepository.countGroupedByResult(user, startDate);

        long validCount = 0;
        long invalidCount = 0;
        long errorCount = 0;
        for (ValidationRequestRepository.ValidationResultCount rc : grouped) {
            switch (rc.getResult()) {
                case VALID -> validCount = rc.getTotal();
                case INVALID -> invalidCount = rc.getTotal();
                case ERROR -> errorCount = rc.getTotal();
            }
        }

        return ValidationDashboardHeader.builder()
                .totalValidations(validCount + invalidCount + errorCount)
                .validCount(validCount)
                .invalidCount(invalidCount)
                .errorCount(errorCount)
                .build();
    }
}