package com.marina.labs.utils;

import com.marina.labs.model.entity.AnonymousValidation;
import com.marina.labs.repository.AnonymousValidationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Slf4j
@Component
@RequiredArgsConstructor
public class AnonymousRateLimiter {

    private static final int MAX_VALIDATIONS_PER_DAY = 5;

    private final AnonymousValidationRepository anonymousValidationRepository;

    @Transactional(readOnly = true)
    public boolean isAllowed(String ipAddress) {
        if (ipAddress == null || ipAddress.isBlank()) {
            log.warn("Null or blank IP address provided to rate limiter");
            return false;
        }

        LocalDate today = LocalDate.now();
        long count = anonymousValidationRepository.countByIpAddressAndDate(ipAddress, today);

        if (count >= MAX_VALIDATIONS_PER_DAY) {
            log.info("Rate limit exceeded for IP: {} (Count: {})", ipAddress, count);
            return false;
        }

        return true;
    }

    @Transactional
    public void recordValidation(String ipAddress, String filename, String documentType, String result) {
        if (ipAddress == null || ipAddress.isBlank()) {
            return;
        }

        AnonymousValidation validation = AnonymousValidation.builder()
                .ipAddress(ipAddress)
                .filename(filename)
                .documentType(documentType)
                .result(result)
                .validationDate(LocalDate.now())
                .build();

        anonymousValidationRepository.save(validation);

        long count = anonymousValidationRepository.countByIpAddressAndDate(ipAddress, LocalDate.now());
        log.debug("Recorded validation for IP: {} (Total today: {}/{})", ipAddress, count, MAX_VALIDATIONS_PER_DAY);
    }

    @Transactional(readOnly = true)
    public int getRemainingValidations(String ipAddress) {
        if (ipAddress == null || ipAddress.isBlank()) {
            return 0;
        }

        LocalDate today = LocalDate.now();
        long count = anonymousValidationRepository.countByIpAddressAndDate(ipAddress, today);

        return Math.max(0, MAX_VALIDATIONS_PER_DAY - (int) count);
    }

    @Transactional
    public void cleanup() {
        LocalDate cutoffDate = LocalDate.now().minusDays(30);
        anonymousValidationRepository.deleteOldRecords(cutoffDate);
        log.info("Cleaned up anonymous validation records older than {}", cutoffDate);
    }

    public int getMaxValidationsPerDay() {
        return MAX_VALIDATIONS_PER_DAY;
    }
}