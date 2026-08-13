package com.marina.labs.repository;

import com.marina.labs.model.entity.BetaKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface BetaKeyRepository extends JpaRepository<BetaKey, UUID> {

    Optional<BetaKey> findByKeyValue(String keyValue);

    List<BetaKey> findAllByOrderByCreatedAtDesc();
}
