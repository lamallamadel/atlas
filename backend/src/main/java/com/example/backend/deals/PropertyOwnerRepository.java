package com.example.backend.deals;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PropertyOwnerRepository extends JpaRepository<PropertyOwnerEntity, Long> {

    /** Propriétaires actuels du bien. */
    List<PropertyOwnerEntity> findByPropertyIdAndEndedOnIsNullOrderById(Long propertyId);
}
