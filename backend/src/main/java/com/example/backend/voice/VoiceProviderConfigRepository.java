package com.example.backend.voice;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VoiceProviderConfigRepository extends JpaRepository<VoiceProviderConfig, Long> {
    Optional<VoiceProviderConfig> findByOrgId(String orgId);
}
