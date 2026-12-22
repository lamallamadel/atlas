package com.example.backend.llm;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LlmProviderConfigRepository extends JpaRepository<LlmProviderConfig, Long> {

    Optional<LlmProviderConfig> findByOrgId(String orgId);
}
