package com.example.backend.meetings;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** L'agence est nommée partout : les travaux de fond n'ont pas le filtre d'agence. */
public interface MemberAbsenceRepository extends JpaRepository<MemberAbsence, Long> {

    Optional<MemberAbsence> findByIdAndOrgId(Long id, String orgId);

    @Query(
            "SELECT a FROM MemberAbsence a WHERE a.orgId = :org AND a.startDate <= :to"
                    + " AND a.endDate >= :from ORDER BY a.startDate, a.id")
    List<MemberAbsence> between(
            @Param("org") String org, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Absences de ces membres qui touchent la période, bornes comprises. */
    @Query(
            "SELECT a FROM MemberAbsence a WHERE a.orgId = :org AND a.userId IN :users"
                    + " AND a.startDate <= :to AND a.endDate >= :from")
    List<MemberAbsence> covering(
            @Param("org") String org,
            @Param("users") Collection<String> users,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
