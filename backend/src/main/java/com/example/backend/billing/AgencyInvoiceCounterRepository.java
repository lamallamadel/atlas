package com.example.backend.billing;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AgencyInvoiceCounterRepository
        extends JpaRepository<AgencyInvoiceCounterEntity, Integer> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from AgencyInvoiceCounterEntity c where c.year = :year")
    Optional<AgencyInvoiceCounterEntity> lockYear(@Param("year") int year);
}
