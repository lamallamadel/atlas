package com.example.backend.people;

import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContactRepository extends JpaRepository<ContactEntity, Long> {

    /** Contacts qui portent ce téléphone ou cet e-mail ; proposés, jamais fusionnés. */
    @Query(
            "SELECT c FROM ContactEntity c WHERE c.orgId = :orgId AND c.archivedAt IS NULL AND"
                    + " (c.phone IN :phones OR LOWER(c.email) = :email) ORDER BY c.id")
    List<ContactEntity> findMatching(
            @Param("orgId") String orgId,
            @Param("phones") Collection<String> phones,
            @Param("email") String email);

    @Query(
            "SELECT c FROM ContactEntity c WHERE c.orgId = :orgId AND c.archivedAt IS NULL AND"
                    + " (LOWER(c.displayName) LIKE :q ESCAPE '\\' OR LOWER(c.email) LIKE :q ESCAPE"
                    + " '\\' OR c.phone LIKE :q ESCAPE '\\')")
    Page<ContactEntity> search(
            @Param("orgId") String orgId, @Param("q") String pattern, Pageable pageable);

    @Query("SELECT c FROM ContactEntity c WHERE c.orgId = :orgId AND c.archivedAt IS NULL")
    Page<ContactEntity> findActive(@Param("orgId") String orgId, Pageable pageable);
}
