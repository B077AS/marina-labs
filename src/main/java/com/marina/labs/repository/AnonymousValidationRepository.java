package com.marina.labs.repository;

import com.marina.labs.model.entity.AnonymousValidation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.UUID;

@Repository
public interface AnonymousValidationRepository extends JpaRepository<AnonymousValidation, UUID> {

    @Query("SELECT COUNT(av) FROM AnonymousValidation av WHERE av.ipAddress = :ipAddress AND av.validationDate = :date")
    long countByIpAddressAndDate(@Param("ipAddress") String ipAddress, @Param("date") LocalDate date);

    @Modifying
    @Query("DELETE FROM AnonymousValidation av WHERE av.validationDate < :cutoffDate")
    void deleteOldRecords(@Param("cutoffDate") LocalDate cutoffDate);
}