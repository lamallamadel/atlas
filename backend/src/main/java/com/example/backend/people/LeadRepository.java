package com.example.backend.people;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LeadRepository extends JpaRepository<LeadEntity, Long> {

    boolean existsByContactId(Long contactId);
}
