package com.example.backend.voice;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VoiceCallRepository extends JpaRepository<VoiceCall, Long> {
    Optional<VoiceCall> findByToken(String token);
}
