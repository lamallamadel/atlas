package com.example.backend.closing;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CompromisClauseRepository extends JpaRepository<CompromisClause, Long> {

    List<CompromisClause> findByDossierIdOrderByPositionAscIdAsc(Long dossierId);
}
