package com.marina.labs.service;

import com.marina.labs.model.entity.User;
import com.marina.labs.repository.EmailVerificationTokenRepository;
import com.marina.labs.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class UnverifiedAccountCleanupScheduler {

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository tokenRepository;

    @Value("${app.unverified-cleanup.retention-days:7}")
    private int retentionDays;

    @Scheduled(cron = "${app.unverified-cleanup.cron:0 30 3 * * *}")
    @Transactional
    public void deleteStaleUnverifiedAccounts() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(retentionDays);
        List<User> staleUsers = userRepository.findByEmailVerifiedFalseAndCreatedAtBefore(cutoff);

        if (staleUsers.isEmpty()) {
            return;
        }

        log.info("Deleting {} unverified account(s) older than {} days", staleUsers.size(), retentionDays);

        for (User user : staleUsers) {
            tokenRepository.findByUser(user).ifPresent(tokenRepository::delete);
            userRepository.delete(user);
        }

        log.info("Unverified account cleanup completed");
    }
}
