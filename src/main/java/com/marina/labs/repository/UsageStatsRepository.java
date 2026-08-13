package com.marina.labs.repository;

import com.marina.labs.model.entity.UsageStats;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface UsageStatsRepository extends JpaRepository<UsageStats, UUID> {
}
