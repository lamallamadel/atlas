package com.example.backend.deals;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.MessageEntity;
import com.example.backend.entity.PartiePrenanteEntity;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.LeadEntity;
import com.example.backend.util.TenantContext;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.time.LocalDateTime;
import org.hibernate.FlushMode;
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
        if (event.getObject() instanceof MessageEntity message && message.getId() == null) {
            linkMessage(event, message);
            return;
        }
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
     * Client principal du dossier, même règle que {@code DealConversionService.personOf} : la
     * personne principale de l'affaire, sinon celle du lead, sinon le propriétaire d'un mandat.
     */
    static final String PERSON_OF_DOSSIER =
            "SELECT COALESCE((SELECT co.contact_id FROM contact_opportunity co WHERE co.id ="
                    + " (SELECT MIN(c2.id) FROM contact_opportunity c2 WHERE c2.opportunity_id ="
                    + " d.opportunity_id)), CASE WHEN d.opportunity_id IS NULL THEN"
                    + " COALESCE(l.contact_id, CASE WHEN d.lead_id IS NULL THEN d.contact_id END)"
                    + " END) FROM dossier d LEFT JOIN lead l ON l.id = d.lead_id WHERE d.id = :id";

    /**
     * Un nouveau message est relié au client principal de son dossier (SF-03, D3), quel que soit le
     * code qui l'écrit. Un dossier pas encore enregistré n'a pas de personne connue : {@code
     * DealConversionService.linkMessages} rattrape ses messages plus tard.
     */
    private static void linkMessage(PersistEvent event, MessageEntity message) {
        Dossier dossier = message.getDossier();
        if (message.getContactId() != null || dossier == null || dossier.getId() == null) {
            return;
        }
        java.util.List<Object> found =
                event.getSession()
                        .createNativeQuery(PERSON_OF_DOSSIER, Object.class)
                        .setParameter("id", dossier.getId())
                        .setHibernateFlushMode(FlushMode.MANUAL)
                        .getResultList();
        // Une seule ligne, dont la valeur est vide quand la personne n'est pas encore connue.
        if (!found.isEmpty() && found.get(0) instanceof Number n) {
            message.setContactId(n.longValue());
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
