package com.example.backend.people;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LeadRepository extends JpaRepository<LeadEntity, Long> {

    boolean existsByContactId(Long contactId);

    /** Lead importé devenu ce contact (SF-31, origine de la donnée). */
    java.util.Optional<LeadEntity> findFirstByContactIdAndImportJobIdIsNotNullOrderByIdAsc(
            Long contactId);
}
