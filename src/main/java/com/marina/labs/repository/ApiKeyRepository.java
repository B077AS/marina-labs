package com.marina.labs.repository;

import com.marina.labs.model.entity.ApiKey;
import com.marina.labs.model.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ApiKeyRepository extends JpaRepository<ApiKey, UUID> {

    Optional<ApiKey> findByKeyId(String keyId);

    List<ApiKey> findByUserOrderByCreatedAtDesc(User user);

    long countByUserAndIsActive(User user, Boolean isActive);

    List<ApiKey> findActiveByUser(User user);
}