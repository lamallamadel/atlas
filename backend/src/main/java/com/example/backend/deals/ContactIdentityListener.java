package com.example.backend.deals;

import com.example.backend.people.ContactEntity;

import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;

import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostUpdateEvent;
import org.hibernate.event.spi.PostUpdateEventListener;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.stereotype.Component;

import java.sql.PreparedStatement;
import java.util.Map;
import java.util.Objects;

/**
 * Un nom, un téléphone ou un e-mail corrigé sur la fiche d'une personne se lit aussitôt sur ses
 * dossiers (R-CRM-06), quel que soit le code qui la corrige : écran, import, agenda de contacts. Le
 * lead d'un dossier qualifié garde l'identité lue par {@link DossierIdentity} : elle suit ici, dans
 * la même transaction, champ par champ. Un contact confidentiel n'est jamais recopié.
 */
@Component
public class ContactIdentityListener implements PostUpdateEventListener {

    /** Champ du contact, colonne du lead. */
    private static final Map<String, String> FIELDS =
            Map.of("displayName", "name", "phone", "phone", "email", "email");

    private final EntityManagerFactory factory;

    public ContactIdentityListener(EntityManagerFactory factory) {
        this.factory = factory;
    }

    @PostConstruct
    void register() {
        factory.unwrap(SessionFactoryImplementor.class)
                .getServiceRegistry()
                .getService(EventListenerRegistry.class)
                .appendListeners(EventType.POST_UPDATE, this);
    }

    @Override
    public void onPostUpdate(PostUpdateEvent event) {
        if (!(event.getEntity() instanceof ContactEntity contact) || contact.isConfidential()) {
            return;
        }
        String[] names = event.getPersister().getPropertyNames();
        for (int i = 0; i < names.length; i++) {
            String column = FIELDS.get(names[i]);
            Object value = event.getState()[i];
            if (column == null
                    || (event.getOldState() != null
                            && Objects.equals(value, event.getOldState()[i]))
                    || (value == null && "name".equals(column))) {
                continue;
            }
            event.getSession()
                    .doWork(
                            connection -> {
                                try (PreparedStatement update =
                                        connection.prepareStatement(
                                                "UPDATE lead SET "
                                                        + column
                                                        + " = ? WHERE org_id = ? AND contact_id ="
                                                        + " ? AND converted_at IS NOT NULL")) {
                                    update.setString(1, (String) value);
                                    update.setString(2, contact.getOrgId());
                                    update.setLong(3, contact.getId());
                                    update.executeUpdate();
                                }
                            });
        }
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        return false;
    }
}
