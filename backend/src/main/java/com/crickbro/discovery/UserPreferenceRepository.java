package com.crickbro.discovery;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserPreferenceRepository extends JpaRepository<UserPreferenceEntity, String> {
    Optional<UserPreferenceEntity> findByOwnerUserId(UUID ownerUserId);
}
