package com.example.backend.deals;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.PartiePrenanteEntity;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.LeadEntity;
import com.example.backend.util.TenantContext;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.time.LocalDateTime;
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
        if (event.getObject() instanceof PartiePrenanteEntity party && party.getId() == null) {
            identify(event.getSession(), party);
            return;
        }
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

    /**
     * Le contact d'une partie prenante : celui du dossier si c'est la même personne, sinon le sien.
     */
    private static void identify(EntityManager em, PartiePrenanteEntity party) {
        if (party.getStartedAt() == null) {
            party.setStartedAt(LocalDateTime.now());
        }
        Dossier dossier = party.getDossier();
        if (party.getContactId() != null || party.getEndedAt() != null || dossier == null) {
            return;
        }
        String name = PartyIdentity.nameOf(party);
        LeadEntity lead =
                dossier.getLeadId() == null ? null : em.find(LeadEntity.class, dossier.getLeadId());
        boolean pending = lead != null && lead.getConvertedAt() == null;
        Long main = lead == null ? dossier.getContactId() : lead.getContactId();
        if (PartyIdentity.isMainPerson(dossier, party, name)) {
            if (pending) {
                PartyIdentity.complete(lead, party, name);
                return;
            }
            ContactEntity known = main == null ? null : em.find(ContactEntity.class, main);
            if (known != null && !known.isConfidential()) {
                PartyIdentity.complete(known, party, name);
                party.setContactId(known.getId());
                return;
            }
        }
        ContactEntity contact = new ContactEntity();
        contact.setOrgId(party.getOrgId() != null ? party.getOrgId() : dossier.getOrgId());
        PartyIdentity.complete(contact, party, name);
        em.persist(contact);
        party.setContactId(contact.getId());
    }

    @Override
    public void onPersist(PersistEvent event, PersistContext createdAlready) {
        onPersist(event);
    }
}
