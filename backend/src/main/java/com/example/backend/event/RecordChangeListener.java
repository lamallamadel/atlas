package com.example.backend.event;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MandateEntity;
import com.example.backend.people.ContactEntity;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostInsertEvent;
import org.hibernate.event.spi.PostInsertEventListener;
import org.hibernate.event.spi.PostUpdateEvent;
import org.hibernate.event.spi.PostUpdateEventListener;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Seul endroit qui annonce {@link RecordChangedEvent}, quel que soit le code qui enregistre. */
@Component
public class RecordChangeListener implements PostInsertEventListener, PostUpdateEventListener {

    private final EntityManagerFactory factory;
    private final ApplicationEventPublisher events;

    public RecordChangeListener(EntityManagerFactory factory, ApplicationEventPublisher events) {
        this.factory = factory;
        this.events = events;
    }

    @PostConstruct
    void register() {
        EventListenerRegistry registry =
                factory.unwrap(SessionFactoryImplementor.class)
                        .getServiceRegistry()
                        .getService(EventListenerRegistry.class);
        registry.appendListeners(EventType.POST_INSERT, this);
        registry.appendListeners(EventType.POST_UPDATE, this);
    }

    @Override
    public void onPostInsert(PostInsertEvent event) {
        publish(event.getEntity(), true, Set.of());
    }

    @Override
    public void onPostUpdate(PostUpdateEvent event) {
        int[] dirty = event.getDirtyProperties();
        String[] names = event.getPersister().getPropertyNames();
        publish(
                event.getEntity(),
                false,
                dirty == null
                        ? Set.of()
                        : IntStream.of(dirty)
                                .mapToObj(i -> names[i])
                                .collect(Collectors.toUnmodifiableSet()));
    }

    private void publish(Object entity, boolean created, Set<String> fields) {
        RecordChangedEvent e =
                switch (entity) {
                    case Dossier d ->
                            event(d.getOrgId(), RecordChangedEvent.Kind.DOSSIER, d.getId(), created, fields);
                    case Annonce a ->
                            event(a.getOrgId(), RecordChangedEvent.Kind.ANNONCE, a.getId(), created, fields);
                    case MandateEntity m ->
                            event(
                                    m.getAgencyOrgId(),
                                    RecordChangedEvent.Kind.MANDATE,
                                    m.getId(),
                                    created,
                                    fields);
                    case ContactEntity c ->
                            event(c.getOrgId(), RecordChangedEvent.Kind.CONTACT, c.getId(), created, fields);
                    default -> null;
                };
        if (e != null) {
            events.publishEvent(e);
        }
    }

    private static RecordChangedEvent event(
            String org, RecordChangedEvent.Kind kind, Long id, boolean created, Set<String> f) {
        return new RecordChangedEvent(org, kind, id, created, f);
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        return false;
    }
}
