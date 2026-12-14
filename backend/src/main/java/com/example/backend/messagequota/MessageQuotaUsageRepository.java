package com.example.backend.messagequota;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MessageQuotaUsageRepository extends JpaRepository<MessageQuotaUsageEntity, Long> {

    Optional<MessageQuotaUsageEntity> findByOrgIdAndPeriod(String orgId, String period);

    /** Ligne verrouillée pour compter un envoi sans en perdre un en parallèle. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from MessageQuotaUsageEntity u where u.orgId = :orgId and u.period = :period")
    Optional<MessageQuotaUsageEntity> lockByOrgIdAndPeriod(
            @Param("orgId") String orgId, @Param("period") String period);
}
