package com.marina.labs.service;

import com.marina.labs.model.entity.UsageStats;
import com.marina.labs.repository.UsageStatsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class UsageResetScheduler {

    private final UsageStatsRepository usageStatsRepository;

    @Scheduled(cron = "${app.usage-reset.cron:0 0 3 1 * *}")
    @Transactional
    public void resetMonthlyUsage() {
        List<UsageStats> allUsageStats = usageStatsRepository.findAll();
        log.info("Starting monthly usage reset for {} accounts", allUsageStats.size());

        allUsageStats.forEach(UsageStats::resetUsage);
        usageStatsRepository.saveAll(allUsageStats);

        log.info("Monthly usage reset completed for {} accounts", allUsageStats.size());
    }
}
