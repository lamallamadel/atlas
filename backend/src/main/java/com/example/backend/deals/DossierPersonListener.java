package com.example.backend.deals;

import com.example.backend.entity.Dossier;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.LeadEntity;
import com.example.backend.util.TenantContext;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PersistContext;
import org.hibernate.event.spi.PersistEvent;
import org.hibernate.event.spi.PersistEventListener;
import org.springframework.stereotype.Component;

/**
 * Tout dossier enregistré a sa personne (ADR 0015), quel que soit le code qui le crée : un lead, ou
 * le contact du propriétaire pour un mandat. Le nom, le téléphone et l'e-mail posés sur le dossier
 * neuf sont écrits sur cette fiche, seul endroit où ils sont gardés.
 */
@Component
public class DossierPersonListener implements PersistEventListener {

    private final EntityManagerFactory factory;

    public DossierPersonListener(EntityManagerFactory factory) {
        this.factory = factory;
    }

    @PostConstruct
    void register() {
        factory.unwrap(SessionFactoryImplementor.class)
                .getServiceRegistry()
                .getService(EventListenerRegistry.class)
                .prependListeners(EventType.PERSIST, this);
    }

    @Override
    public void onPersist(PersistEvent event) {
        if (!(event.getObject() instanceof Dossier dossier) || dossier.getId() != null) {
            return;
        }
        String orgId = dossier.getOrgId() != null ? dossier.getOrgId() : TenantContext.getOrgId();
        if (orgId == null) {
            return;
        }
        if (DealConversionService.isMandate(dossier)) {
            if (dossier.getContactId() == null
                    && dossier.getOpportunityId() == null
                    && DealConversionService.hasIdentity(dossier)) {
                ContactEntity owner = DealConversionService.contactOf(dossier, orgId);
                event.getSession().persist(owner);
                dossier.setContactId(owner.getId());
            }
        } else if (dossier.getLeadId() == null) {
            LeadEntity lead = new LeadEntity();
            lead.setOrgId(orgId);
            DealConversionService.copyIdentity(dossier, lead);
            event.getSession().persist(lead);
            dossier.setLeadId(lead.getId());
        }
    }

    @Override
    public void onPersist(PersistEvent event, PersistContext createdAlready) {
        onPersist(event);
    }
}
