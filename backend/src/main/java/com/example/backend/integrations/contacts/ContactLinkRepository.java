package com.example.backend.integrations.contacts;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactLinkRepository extends JpaRepository<ContactLink, Long> {

    List<ContactLink> findByConnectionIdOrderByIdAsc(Long connectionId);

    Optional<ContactLink> findByConnectionIdAndExternalId(Long connectionId, String externalId);

    List<ContactLink> findByConnectionIdAndExternalIdIn(
            Long connectionId, Collection<String> externalIds);

    List<ContactLink> findByOrgIdAndContactIdOrderByIdAsc(String orgId, Long contactId);
}
