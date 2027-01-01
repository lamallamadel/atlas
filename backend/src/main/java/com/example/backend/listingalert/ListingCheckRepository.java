package com.example.backend.listingalert;

import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ListingCheckRepository extends JpaRepository<ListingCheck, Long> {

    long countByOrgIdAndCheckedAtGreaterThanEqual(String orgId, LocalDateTime since);
}
