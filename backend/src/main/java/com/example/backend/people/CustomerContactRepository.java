package com.example.backend.people;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerContactRepository extends JpaRepository<CustomerContactEntity, Long> {

    List<CustomerContactEntity> findByContactIdOrderById(Long contactId);

    List<CustomerContactEntity> findByCustomerIdInOrderById(Collection<Long> customerIds);
}
