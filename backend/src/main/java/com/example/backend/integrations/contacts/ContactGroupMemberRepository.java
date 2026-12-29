package com.example.backend.integrations.contacts;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactGroupMemberRepository extends JpaRepository<ContactGroupMember, Long> {

    List<ContactGroupMember> findByGroupIdIn(Collection<Long> groupIds);

    List<ContactGroupMember> findByGroupIdInAndExternalIdIn(
            Collection<Long> groupIds, Collection<String> externalIds);
}
