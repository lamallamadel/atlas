package com.example.backend.people;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerRepository extends JpaRepository<CustomerEntity, Long> {

    @Query(
            "SELECT c FROM CustomerEntity c WHERE c.orgId = :orgId AND c.archivedAt IS NULL AND"
                    + " LOWER(COALESCE(c.displayName, '')) LIKE :q ESCAPE '\\'")
    Page<CustomerEntity> search(
            @Param("orgId") String orgId, @Param("q") String pattern, Pageable pageable);
}
