package com.marina.labs.repository;

import com.marina.labs.model.entity.ValidationError;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ValidationErrorRepository extends JpaRepository<ValidationError, UUID> {
}