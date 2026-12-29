package com.example.backend.integrations.contacts;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactGroupFollowRepository extends JpaRepository<ContactGroupFollow, Long> {

    List<ContactGroupFollow> findByConnectionIdOrderByIdAsc(Long connectionId);

    Optional<ContactGroupFollow> findByConnectionIdAndExternalId(
            Long connectionId, String externalId);
}
