package com.example.backend.deals;

import com.example.backend.accounting.FeeDocumentKind;
import com.example.backend.accounting.FeeInvoiceRequest;
import com.example.backend.accounting.FeeInvoiceRequestRepository;
import com.example.backend.accounting.FeeRequestStatus;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.PartiePrenanteEntity;
import com.example.backend.entity.enums.PartiePrenanteRole;
import com.example.backend.event.DossierStatusChangedEvent;
import com.example.backend.owner.PhoneNumbers;
import com.example.backend.people.CampaignContactRepository;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.CustomerContactEntity;
import com.example.backend.people.CustomerContactRepository;
import com.example.backend.people.CustomerEntity;
import com.example.backend.people.CustomerRepository;
import com.example.backend.people.LeadEntity;
import com.example.backend.people.LeadRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.ClientAuthTokenRepository;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MandateRepository;
import com.example.backend.repository.PartiePrenanteRepository;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflowCatalog;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Conversion en deux temps (ADR 0015), dans la transaction du changement de statut : à Qualifié, le
 * lead donne un contact et une opportunité ; à la conclusion (affaire gagnée ou mandat signé), le
 * compte s'ouvre et le client est créé s'il n'existe pas. Le dossier reste le même et garde seul le
 * statut (ADR 0004).
 *
 * <p>Une personne déjà connue n'est jamais reprise d'office, même avec le même téléphone : l'agent
 * la choisit ({@link #chooseContact}). Appelable hors requête (webhooks, rattrapage) : l'agence est
 * toujours celle du dossier.
 */
@Service
public class DealConversionService {

    /** États d'avant la qualification : rien à convertir. */
    private static final Set<String> BEFORE_CONVERSION =
            Set.of(
                    DossierStatusCodes.CRM_NEW,
                    DossierStatusCodes.CRM_QUALIFYING,
                    DossierWorkflowCatalog.MANDATE_PENDING,
                    DossierWorkflowCatalog.B2B_NEW);

    private static final Set<String> LOST =
            Set.of(DossierStatusCodes.CRM_CLOSED_LOST, DossierWorkflowCatalog.B2B_LOST);

    /** Nom du dossier d'un bien confié dont le propriétaire est anonyme ou confidentiel. */
    public static final String UNNAMED_OWNER = "Bien confié à l'agence";

    static final String CONFIDENTIAL = "Propriétaire confidentiel";

    private static final String LOST_REASON = "Affaire perdue";

    private static final String SETTLED_REASON = "Honoraires réglés";

    private final DossierRepository dossiers;
    private final AnnonceRepository annonces;
    private final PartiePrenanteRepository parties;
    private final LeadRepository leads;
    private final ContactRepository contacts;
    private final CampaignContactRepository campaignContacts;
    private final CustomerRepository customers;
    private final CustomerContactRepository customerContacts;
    private final OpportunityRepository opportunities;
    private final ContactOpportunityRepository roles;
    private final AccountRepository accounts;
    private final ConsentementRepository consents;
    private final FeeInvoiceRequestRepository invoices;
    private final ClientAuthTokenRepository links;
    private final MandateRepository mandates;
    private final PropertyOwnerRepository propertyOwners;
    private final com.example.backend.repository.MessageRepository messages;
    private com.example.backend.people.SocieteRepository societes;

    /** Société notée sur un lead importé (SF-03, EX-CRM-039), reportée sur son contact. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSocietes(com.example.backend.people.SocieteRepository societes) {
        this.societes = societes;
    }

    public DealConversionService(
            DossierRepository dossiers,
            AnnonceRepository annonces,
            PartiePrenanteRepository parties,
            LeadRepository leads,
            ContactRepository contacts,
            CampaignContactRepository campaignContacts,
            CustomerRepository customers,
            CustomerContactRepository customerContacts,
            OpportunityRepository opportunities,
            ContactOpportunityRepository roles,
            AccountRepository accounts,
            ConsentementRepository consents,
            FeeInvoiceRequestRepository invoices,
            ClientAuthTokenRepository links,
            MandateRepository mandates,
            PropertyOwnerRepository propertyOwners,
            com.example.backend.repository.MessageRepository messages) {
        this.dossiers = dossiers;
        this.annonces = annonces;
        this.parties = parties;
        this.leads = leads;
        this.contacts = contacts;
        this.campaignContacts = campaignContacts;
        this.customers = customers;
        this.customerContacts = customerContacts;
        this.opportunities = opportunities;
        this.roles = roles;
        this.accounts = accounts;
        this.consents = consents;
        this.invoices = invoices;
        this.links = links;
        this.mandates = mandates;
        this.propertyOwners = propertyOwners;
        this.messages = messages;
    }

    @EventListener
    @Transactional
    public void onStatus(DossierStatusChangedEvent event) {
        if (event.getDossier() == null || event.getDossier().getId() == null) {
            return;
        }
        String code =
                event.getToCode() != null
                        ? event.getToCode()
                        : DossierStatusCodes.toCode(event.getToStatus());
        dossiers.findById(event.getDossier().getId()).ifPresent(d -> sync(d, code));
    }

    /** Met les personnes, l'affaire et les comptes au niveau du statut du dossier ; rejouable. */
    @Transactional
    public void sync(Dossier dossier, String rawCode) {
        String code = DossierStatusCodes.normalize(rawCode);
        openLead(dossier);
        if (code == null || BEFORE_CONVERSION.contains(code)) {
            linkMessages(dossier);
            return;
        }
        if (LOST.contains(code)) {
            closeAccounts(dossier);
            linkMessages(dossier);
            return;
        }
        convert(dossier);
        AccountEntity.Kind account = accountKind(dossier, code);
        if (account != null) {
            openAccount(dossier, account);
        }
        linkMessages(dossier);
    }

    /**
     * Les messages du dossier suivent son client principal (SF-03, D3), y compris ceux écrits avant
     * que le lead ait un contact.
     */
    @Transactional
    public void linkMessages(Dossier dossier) {
        if (dossier.getId() == null) {
            return;
        }
        Long person = personOf(dossier);
        if (person != null) {
            messages.linkToContact(dossier.getId(), person);
        }
    }

    /** Lead du dossier, créé s'il manque ; pour un mandat, le contact de son propriétaire. */
    @Transactional
    public void openLead(Dossier dossier) {
        if (isMandate(dossier)) {
            openOwner(dossier);
            return;
        }
        if (dossier.getLeadId() != null) {
            return;
        }
        LeadEntity lead = new LeadEntity();
        lead.setOrgId(dossier.getOrgId());
        copyIdentity(dossier, lead);
        dossier.setLeadId(leads.save(lead).getId());
        dossiers.save(dossier);
    }

    private void openOwner(Dossier dossier) {
        if (dossier.getContactId() != null
                || dossier.getOpportunityId() != null
                || !hasIdentity(dossier)) {
            return;
        }
        dossier.setContactId(newContact(dossier).getId());
        dossiers.save(dossier);
    }

    /** Un bien confié sans nom de propriétaire n'a personne à enregistrer. */
    static boolean hasIdentity(Dossier d) {
        return !UNNAMED_OWNER.equals(d.getLeadName())
                && Stream.of(d.getLeadName(), d.getLeadPhone(), d.getLeadEmail())
                        .anyMatch(v -> v != null && !v.isBlank());
    }

    private ContactEntity newContact(Dossier dossier) {
        return contacts.save(contactOf(dossier, dossier.getOrgId()));
    }

    static ContactEntity contactOf(Dossier dossier, String orgId) {
        ContactEntity contact = new ContactEntity();
        contact.setOrgId(orgId);
        contact.setDisplayName(dossier.getLeadName());
        contact.setPhone(dossier.getLeadPhone());
        contact.setEmail(dossier.getLeadEmail());
        return contact;
    }

    private void convert(Dossier dossier) {
        if (dossier.getOpportunityId() != null) {
            return;
        }
        LeadEntity lead =
                dossier.getLeadId() == null
                        ? null
                        : leads.findById(dossier.getLeadId()).orElse(null);
        Long known = lead == null ? dossier.getContactId() : lead.getContactId();
        ContactEntity contact = known == null ? null : contacts.findById(known).orElse(null);
        if (contact == null) {
            contact = newContact(dossier);
        }
        if (isMandate(dossier)) {
            dossier.setContactId(contact.getId());
        }
        if (lead != null) {
            // Société notée par l'import (SF-03), lue avant que l'identité du dossier ne recopie
            // les détails du lead.
            Object societe = lead.getDetails() == null ? null : lead.getDetails().get("societeId");
            copyIdentity(dossier, lead);
            if (known == null) {
                contact.setFirstName(PartyIdentity.cut(lead.getFirstName()));
                contact.setLastName(PartyIdentity.cut(lead.getLastName()));
                contact.setAddress(lead.getAddress());
                if (societe instanceof Number n
                        && contact.getSocieteId() == null
                        && societes != null
                        && societes.findById(n.longValue())
                                .filter(x -> x.getOrgId().equals(dossier.getOrgId()))
                                .isPresent()) {
                    contact.setSocieteId(n.longValue());
                }
                contacts.save(contact);
            }
            lead.setContactId(contact.getId());
            lead.setConvertedAt(LocalDateTime.now());
            leads.save(lead);
        }
        OpportunityEntity opportunity = new OpportunityEntity();
        opportunity.setOrgId(dossier.getOrgId());
        opportunity.setKind(kind(dossier));
        MandateEntity mandate =
                isMandate(dossier) ? mandates.findByDossierId(dossier.getId()).orElse(null) : null;
        if (mandate != null) {
            opportunity.setOrigin(OpportunityEntity.Origin.ATLAS);
            opportunity.setPropertyId(mandate.getPropertyId());
        }
        opportunities.save(opportunity);
        ContactOpportunityEntity main =
                link(dossier.getOrgId(), contact.getId(), opportunity.getId());
        if (mandate != null) {
            main.setPropertyOwnerId(ownerRow(mandate).getId());
            roles.save(main);
        }
        dossier.setOpportunityId(opportunity.getId());
        dossiers.save(dossier);
        attachConsents(dossier, contact.getId());
        for (PartiePrenanteEntity party : parties.findByDossierId(dossier.getId())) {
            if (party.getContactId() == null) {
                party.setContactId(contact.getId());
                parties.save(party);
            }
        }
        parties.linkPastRoles(dossier.getOrgId(), dossier.getId(), contact.getId());
    }

    /**
     * Type du dossier précisé (SF-03 EX-CRM-057) : l'affaire déjà ouverte prend la nature du
     * nouveau type, donc le compte ouvert à la conclusion (EX-CRM-022). Les personnes inscrites
     * comme acquéreurs d'un dossier devenu une location en deviennent les locataires ; l'ancien
     * rôle reste dans l'historique. L'inverse n'est pas fait : un achat peut porter le locataire en
     * place. Rejouable.
     */
    @Transactional
    public void caseTypeChanged(Dossier dossier) {
        if (kind(dossier) == OpportunityEntity.Kind.RENTAL) {
            for (PartiePrenanteEntity party : parties.findByDossierId(dossier.getId())) {
                if (party.getRole() == PartiePrenanteRole.BUYER) {
                    party.setRole(PartiePrenanteRole.TENANT);
                    roleChanged(party, PartiePrenanteRole.BUYER);
                    party.setUpdatedAt(LocalDateTime.now());
                    parties.save(party);
                }
            }
        }
        if (dossier.getOpportunityId() == null) {
            return;
        }
        opportunities
                .findById(dossier.getOpportunityId())
                .filter(o -> o.getKind() != kind(dossier))
                .ifPresent(
                        o -> {
                            o.setKind(kind(dossier));
                            opportunities.save(o);
                        });
    }

    /** Partie prenante choisie parmi les contacts de l'agence. */
    @Transactional(readOnly = true)
    public void takeContact(PartiePrenanteEntity party, Long contactId) {
        ContactEntity c =
                contacts.findById(contactId)
                        .orElseThrow(
                                () ->
                                        new jakarta.persistence.EntityNotFoundException(
                                                "Contact introuvable"));
        if (c.isConfidential()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT,
                    "Un propriétaire confidentiel ne se choisit pas comme personne d'un dossier.");
        }
        party.setContactId(c.getId());
        party.setName(c.getDisplayName());
        party.setFirstName(c.getFirstName());
        party.setLastName(c.getLastName());
        party.setPhone(c.getPhone());
        party.setEmail(c.getEmail());
        party.setAddress(c.getAddress());
    }

    /** Les rôles d'une fiche remplacée par une autre suivent la personne choisie. */
    void moveParties(Long dossierId, Long from, Long to) {
        parties.findByDossierId(dossierId).stream()
                .filter(p -> from.equals(p.getContactId()))
                .forEach(p -> p.setContactId(to));
        parties.flush();
    }

    /** Rôle changé : l'ancien reste dans l'historique, le nouveau commence maintenant. */
    @Transactional
    public void roleChanged(PartiePrenanteEntity party, PartiePrenanteRole before) {
        LocalDateTime now = LocalDateTime.now();
        closedRole(party.getDossier(), party.getContactId(), before, party.getStartedAt(), now);
        party.setStartedAt(now);
    }

    void closedRole(
            Dossier dossier,
            Long contactId,
            PartiePrenanteRole role,
            LocalDateTime from,
            LocalDateTime to) {
        PartiePrenanteEntity past = new PartiePrenanteEntity();
        past.setOrgId(dossier.getOrgId());
        past.setDossier(dossier);
        past.setContactId(contactId);
        past.setRole(role);
        past.setStartedAt(from);
        past.setEndedAt(to);
        parties.save(past);
    }

    /** Coordonnées corrigées depuis la partie prenante : elles vont sur la fiche de la personne. */
    @Transactional
    public void partyChanged(PartiePrenanteEntity party) {
        String name = PartyIdentity.nameOf(party);
        if (party.getContactId() == null) {
            leads.findById(party.getDossier().getLeadId())
                    .ifPresent(
                            l -> {
                                keep(name, l::setName);
                                keep(party.getFirstName(), l::setFirstName);
                                keep(party.getLastName(), l::setLastName);
                                keep(party.getPhone(), l::setPhone);
                                keep(party.getEmail(), l::setEmail);
                                keep(party.getAddress(), l::setAddress);
                                leads.save(l);
                            });
            return;
        }
        ContactEntity c = contacts.findById(party.getContactId()).orElse(null);
        if (c == null || c.isConfidential()) {
            return;
        }
        // Une fiche qui sert ailleurs ne perd rien parce qu'un champ manque ici. Un ancien rôle
        // dans ce même dossier n'est pas un autre usage.
        boolean only =
                parties.countDossiersByContact(c.getId()) <= 1
                        && !c.getId().equals(personOf(party.getDossier()));
        set(only, name, c::setDisplayName);
        set(only, PartyIdentity.cut(party.getFirstName()), c::setFirstName);
        set(only, PartyIdentity.cut(party.getLastName()), c::setLastName);
        set(only, party.getPhone(), c::setPhone);
        set(only, party.getEmail(), c::setEmail);
        set(only, party.getAddress(), c::setAddress);
        contacts.save(c);
    }

    private static void keep(String value, java.util.function.Consumer<String> setter) {
        set(false, value, setter);
    }

    private static void set(
            boolean evenEmpty, String value, java.util.function.Consumer<String> setter) {
        if (evenEmpty || !PartyIdentity.blank(value)) {
            setter.accept(value);
        }
    }

    /**
     * Personnes du même côté que le client principal : coacheteur, colocataire, copropriétaire.
     * Jamais l'autre partie, le notaire ou la banque, ni un contact confidentiel.
     */
    @Transactional(readOnly = true)
    public List<ContactEntity> coHolders(Dossier dossier) {
        if (dossier.getOpportunityId() == null) {
            return List.of();
        }
        List<ContactOpportunityEntity> deal =
                roles.findByOpportunityIdOrderById(dossier.getOpportunityId());
        if (deal.isEmpty()) {
            return List.of();
        }
        Set<String> side =
                switch (mainRole(dossier)) {
                    case "OWNER" -> Set.of("OWNER", "SELLER", "LANDLORD");
                    case "BUYER" -> Set.of("BUYER");
                    case "TENANT" -> Set.of("TENANT");
                    default -> Set.of();
                };
        Long main = deal.get(0).getContactId();
        java.util.stream.Stream<Long> owners =
                deal.stream()
                        .filter(r -> r.getPropertyOwnerId() != null)
                        .map(ContactOpportunityEntity::getContactId);
        java.util.stream.Stream<Long> sameSide =
                parties.findByDossierId(dossier.getId()).stream()
                        .filter(p -> p.getContactId() != null)
                        .filter(p -> side.contains(p.getRole().name()))
                        .map(PartiePrenanteEntity::getContactId);
        return java.util.stream.Stream.concat(owners, sameSide)
                .filter(id -> !id.equals(main))
                .distinct()
                .map(id -> contacts.findById(id).orElse(null))
                .filter(c -> c != null && dossier.getOrgId().equals(c.getOrgId()))
                .filter(c -> !c.isConfidential() && c.getArchivedAt() == null)
                .toList();
    }

    /**
     * L'agent reconnaît une personne déjà connue. Avant la qualification, le choix attend sur le
     * lead ; après, le contact créé par la conversion est remplacé, puis effacé s'il ne sert plus.
     */
    @Transactional
    public void chooseContact(Dossier dossier, ContactEntity chosen) {
        openLead(dossier);
        Long before = personOf(dossier);
        LeadEntity lead =
                dossier.getLeadId() == null
                        ? null
                        : leads.findById(dossier.getLeadId()).orElse(null);
        if (lead != null) {
            lead.setContactId(chosen.getId());
            leads.saveAndFlush(lead);
        }
        attachConsents(dossier, chosen.getId());
        if (before != null && !before.equals(chosen.getId())) {
            moveParties(dossier.getId(), before, chosen.getId());
        }
        // Les liens déjà remis n'ouvrent pas les dossiers de la personne choisie : seul un nouveau
        // lien le fait.
        links
                .findByOrgIdAndDossierIdOrderByCreatedAtDesc(dossier.getOrgId(), dossier.getId())
                .stream()
                .filter(t -> !t.isCoHolder())
                .filter(t -> !chosen.getId().equals(t.getContactId()))
                .forEach(t -> t.setContactId(null));
        links.flush();
        Long owner = dossier.getContactId();
        if (isMandate(dossier)) {
            dossier.setContactId(chosen.getId());
            dossiers.saveAndFlush(dossier);
        }
        if (dossier.getOpportunityId() == null) {
            linkMessages(dossier);
            if (owner != null && !owner.equals(chosen.getId())) {
                deleteIfUnused(owner);
            }
            return;
        }
        ContactOpportunityEntity main = mainLink(dossier);
        if (main == null || main.getContactId().equals(chosen.getId())) {
            return;
        }
        Long previous = main.getContactId();
        // Déjà lié avec ce rôle : un seul lien suffit.
        roles.findByOpportunityIdOrderById(dossier.getOpportunityId()).stream()
                .filter(r -> !r.getId().equals(main.getId()))
                .filter(r -> r.getContactId().equals(chosen.getId()))
                .forEach(roles::delete);
        roles.flush();
        main.setContactId(chosen.getId());
        roles.saveAndFlush(main);
        linkMessages(dossier);

        for (AccountEntity account :
                accounts.findByOpportunityIdOrderById(dossier.getOpportunityId())) {
            Long holder = account.getCustomerId();
            boolean ofPrevious =
                    customerContacts.findByContactIdOrderById(previous).stream()
                            .anyMatch(cc -> cc.getCustomerId().equals(holder));
            if (!ofPrevious) {
                continue;
            }
            account.setCustomerId(customerOf(chosen).getId());
            accounts.saveAndFlush(account);
            if (!accounts.existsByCustomerId(holder)) {
                customerContacts.deleteAll(
                        customerContacts.findByCustomerIdInOrderById(List.of(holder)));
                customerContacts.flush();
                customers.deleteById(holder);
                customers.flush();
            }
        }
        if (!isUsed(previous)) {
            contacts.deleteById(previous);
        }
    }

    /** Nom, téléphone ou e-mail complétés après la création du dossier. */
    @Transactional
    public void identityChanged(Dossier dossier) {
        LeadEntity lead =
                dossier.getLeadId() == null
                        ? null
                        : leads.findById(dossier.getLeadId()).orElse(null);
        identityChanged(
                dossier,
                lead == null ? null : lead.getName(),
                lead == null ? null : lead.getPhone());
    }

    /**
     * L'identité corrigée sur le dossier suit sur le lead, et sur le contact pour chaque champ
     * changé (R-CRM-06) : un champ laissé tel quel ne remplace pas celui d'un contact choisi par
     * l'agent. Un contact confidentiel n'est jamais touché d'ici.
     */
    @Transactional
    public void identityChanged(Dossier dossier, String oldName, String oldPhone) {
        LeadEntity lead =
                dossier.getLeadId() == null
                        ? null
                        : leads.findById(dossier.getLeadId()).orElse(null);
        String oldEmail = lead == null ? null : lead.getEmail();
        if (lead != null) {
            oldName = lead.getName();
            oldPhone = lead.getPhone();
        }
        String nameBefore = oldName;
        String phoneBefore = oldPhone;
        if (lead != null) {
            copyIdentity(dossier, lead);
            leads.save(lead);
            if (lead.getContactId() == null || lead.getConvertedAt() == null) {
                return;
            }
        } else if (dossier.getContactId() == null) {
            openLead(dossier);
            return;
        }
        contacts.findById(lead != null ? lead.getContactId() : dossier.getContactId())
                .filter(c -> !c.isConfidential())
                .ifPresent(
                        c -> {
                            if (!PartyIdentity.blank(dossier.getLeadName())
                                    && !Objects.equals(dossier.getLeadName(), nameBefore)) {
                                c.setDisplayName(dossier.getLeadName());
                            }
                            if (changed(
                                    phoneBefore,
                                    PhoneNumbers.canonical(dossier.getLeadPhone()))) {
                                c.setPhone(dossier.getLeadPhone());
                            }
                            if (changed(oldEmail, dossier.getLeadEmail())) {
                                c.setEmail(dossier.getLeadEmail());
                            }
                            contacts.save(c);
                        });
    }

    private static boolean changed(String before, String now) {
        return !Objects.equals(
                PartyIdentity.blank(before) ? null : before,
                PartyIdentity.blank(now) ? null : now);
    }

    /** Nouveau consentement : il garde le lead, et la personne si elle est connue. */
    @Transactional(readOnly = true)
    public void stampConsent(Dossier dossier, ConsentementEntity consent) {
        consent.setLeadId(dossier.getLeadId());
        consent.setContactId(personOf(dossier));
    }

    private void attachConsents(Dossier dossier, Long contactId) {
        consents.attachToPerson(dossier.getId(), contactId, dossier.getLeadId());
    }

    /** Client principal du dossier, s'il est connu : celui de l'affaire, sinon celui du lead. */
    @Transactional(readOnly = true)
    public Long personOf(Dossier dossier) {
        if (dossier.getOpportunityId() != null) {
            ContactOpportunityEntity main = mainLink(dossier);
            return main == null ? null : main.getContactId();
        }
        return dossier.getLeadId() == null
                ? dossier.getContactId()
                : leads.findById(dossier.getLeadId()).map(LeadEntity::getContactId).orElse(null);
    }

    /** Prix de la vente conclue, en centimes ; null pour une location (son prix est un loyer). */
    @Transactional(readOnly = true)
    public Long salePriceCents(Dossier dossier) {
        if (dossier.getOpportunityId() == null
                || String.valueOf(dossier.getCaseType()).contains("RENT")) {
            return null;
        }
        return opportunities
                .findById(dossier.getOpportunityId())
                .map(OpportunityEntity::getFinalPrice)
                .map(
                        p ->
                                p.movePointRight(2)
                                        .setScale(0, java.math.RoundingMode.HALF_UP)
                                        .longValueExact())
                .orElse(null);
    }

    /** Compte de celui qui paie : le vendeur ou bailleur d'un mandat, l'acheteur ou locataire. */
    @Transactional(readOnly = true)
    public Long accountOfPayer(Dossier dossier, String payer) {
        if (dossier.getOpportunityId() == null || payer == null) {
            return null;
        }
        Set<AccountEntity.Kind> kinds =
                "SELLER".equals(payer)
                        ? Set.of(AccountEntity.Kind.SALE, AccountEntity.Kind.MANAGEMENT)
                        : Set.of(AccountEntity.Kind.PURCHASE, AccountEntity.Kind.TENANCY);
        return accounts.findByOpportunityIdOrderById(dossier.getOpportunityId()).stream()
                .filter(a -> kinds.contains(a.getKind()))
                .map(AccountEntity::getId)
                .findFirst()
                .orElse(null);
    }

    /**
     * Un compte de vente ou d'achat se clôt quand tous les honoraires du dossier sont réglés, et se
     * rouvre si un règlement est annulé. Un compte clos par l'agence ne bouge pas.
     */
    @Transactional
    public void feesChanged(String orgId, Long dossierId) {
        if (dossierId == null) {
            // Honoraires de gestion : le compte vit au-delà d'un mois réglé.
            return;
        }
        Dossier dossier =
                dossiers.findById(dossierId)
                        .filter(d -> d.getOrgId().equals(orgId) && d.getOpportunityId() != null)
                        .orElse(null);
        if (dossier == null) {
            return;
        }
        List<FeeRequestStatus> states =
                invoices.findByDossierIdOrderByIdAsc(dossierId).stream()
                        .filter(r -> r.getKind() == FeeDocumentKind.INVOICE)
                        .map(FeeInvoiceRequest::getStatus)
                        .filter(s -> s != FeeRequestStatus.CANCELLED)
                        .toList();
        boolean settled =
                states.contains(FeeRequestStatus.PAID)
                        && states.stream()
                                .allMatch(
                                        s ->
                                                s == FeeRequestStatus.PAID
                                                        || s == FeeRequestStatus.CREDITED);
        for (AccountEntity a : accounts.findByOpportunityIdOrderById(dossier.getOpportunityId())) {
            if (a.getKind() != AccountEntity.Kind.SALE
                    && a.getKind() != AccountEntity.Kind.PURCHASE) {
                continue;
            }
            if (settled && a.getStatus() != AccountEntity.Status.CLOSED) {
                a.setStatus(AccountEntity.Status.CLOSED);
                a.setClosedAt(LocalDateTime.now());
                a.setCloseReason(SETTLED_REASON);
            } else if (!settled && SETTLED_REASON.equals(a.getCloseReason())) {
                a.setStatus(AccountEntity.Status.ACTIVE);
                a.setClosedAt(null);
                a.setCloseReason(null);
            }
            accounts.save(a);
        }
    }

    /** Lien de la personne principale : le premier de l'affaire, créé avec elle. */
    ContactOpportunityEntity mainLink(Dossier dossier) {
        return roles.findByOpportunityIdOrderById(dossier.getOpportunityId()).stream()
                .findFirst()
                .orElse(null);
    }

    private void openAccount(Dossier dossier, AccountEntity.Kind kind) {
        boolean opened =
                accounts.findByOpportunityIdOrderById(dossier.getOpportunityId()).stream()
                        .anyMatch(a -> a.getKind() == kind);
        ContactOpportunityEntity main = opened ? null : mainLink(dossier);
        if (main == null) {
            return;
        }
        ContactEntity holder = contacts.findById(main.getContactId()).orElseThrow();
        AccountEntity account = new AccountEntity();
        account.setOrgId(dossier.getOrgId());
        account.setCustomerId(customerOf(holder).getId());
        account.setOpportunityId(dossier.getOpportunityId());
        Long entrusted =
                opportunities
                        .findById(dossier.getOpportunityId())
                        .map(OpportunityEntity::getPropertyId)
                        .orElse(null);
        account.setPropertyId(
                entrusted != null || dossier.getAnnonceId() == null
                        ? entrusted
                        : annonces.findById(dossier.getAnnonceId())
                                .map(Annonce::getPropertyId)
                                .orElse(null));
        account.setKind(kind);
        account.setStatus(AccountEntity.Status.OPEN);
        account.setOpenedAt(LocalDateTime.now());
        accounts.save(account);
    }

    /** Ligne du propriétaire de l'espace Atlas sur son bien, la même pour toutes les agences. */
    private PropertyOwnerEntity ownerRow(MandateEntity mandate) {
        return propertyOwners
                .findByPropertyIdAndEndedOnIsNullOrderById(mandate.getPropertyId())
                .stream()
                .filter(o -> mandate.getOwnerOrgId().equals(o.getOwnerOrgId()))
                .findFirst()
                .orElseGet(
                        () ->
                                propertyOwners.save(
                                        new PropertyOwnerEntity(
                                                mandate.getPropertyId(),
                                                mandate.getOwnerOrgId(),
                                                null,
                                                null)));
    }

    /** Le client principal du dossier est-il un propriétaire confidentiel ? */
    @Transactional(readOnly = true)
    public boolean isConfidential(Dossier dossier) {
        Long person = personOf(dossier);
        return person != null
                && contacts.findById(person).filter(ContactEntity::isConfidential).isPresent();
    }

    /** Efface un contact que plus rien ne cite. */
    @Transactional
    public void deleteIfUnused(Long contactId) {
        if (!isUsed(contactId)) {
            contacts.deleteById(contactId);
        }
    }

    /** Client dont ce contact est titulaire, créé s'il n'existe pas. */
    private CustomerEntity customerOf(ContactEntity contact) {
        for (CustomerContactEntity link :
                customerContacts.findByContactIdOrderById(contact.getId())) {
            if (link.getRole() == CustomerContactEntity.Role.REPRESENTATIVE) {
                continue;
            }
            CustomerEntity known = customers.findById(link.getCustomerId()).orElse(null);
            if (known != null && known.getArchivedAt() == null) {
                return known;
            }
        }
        CustomerEntity customer = new CustomerEntity();
        customer.setOrgId(contact.getOrgId());
        customer.setDisplayName(contact.isConfidential() ? CONFIDENTIAL : contact.getDisplayName());
        customers.save(customer);
        CustomerContactEntity holder = new CustomerContactEntity();
        holder.setOrgId(contact.getOrgId());
        holder.setCustomerId(customer.getId());
        holder.setContactId(contact.getId());
        holder.setRole(CustomerContactEntity.Role.HOLDER);
        customerContacts.save(holder);
        return customer;
    }

    private void closeAccounts(Dossier dossier) {
        if (dossier.getOpportunityId() == null) {
            return;
        }
        for (AccountEntity a : accounts.findByOpportunityIdOrderById(dossier.getOpportunityId())) {
            if (a.getStatus() != AccountEntity.Status.CLOSED) {
                a.setStatus(AccountEntity.Status.CLOSED);
                a.setClosedAt(LocalDateTime.now());
                a.setCloseReason(LOST_REASON);
                accounts.save(a);
            }
        }
    }

    private boolean isUsed(Long contactId) {
        return roles.existsByContactId(contactId)
                || parties.countByContact(contactId) > 0
                || dossiers.countByContactWithArchived(contactId) > 0
                || leads.existsByContactId(contactId)
                || campaignContacts.existsByContactId(contactId)
                || consents.existsByContactId(contactId)
                || links.existsByContactId(contactId)
                || messages.countByContactWithArchived(contactId) > 0
                || !customerContacts.findByContactIdOrderById(contactId).isEmpty();
    }

    private ContactOpportunityEntity link(String orgId, Long contactId, Long opportunityId) {
        ContactOpportunityEntity link = new ContactOpportunityEntity();
        link.setOrgId(orgId);
        link.setContactId(contactId);
        link.setOpportunityId(opportunityId);
        return roles.save(link);
    }

    private static boolean same(String a, String b) {
        return a != null
                && b != null
                && !a.isBlank()
                && a.strip().toLowerCase(Locale.ROOT).equals(b.strip().toLowerCase(Locale.ROOT));
    }

    private static String cut(String name) {
        return name != null && name.length() > 120 ? name.substring(0, 120) : name;
    }

    static void copyIdentity(Dossier dossier, LeadEntity lead) {
        lead.setName(dossier.getLeadName());
        lead.setPhone(dossier.getLeadPhone());
        lead.setEmail(dossier.getLeadEmail());
        lead.setDetails(dossier.getLeadDetails());
        lead.setSource(
                dossier.getLeadSource() != null || dossier.getSource() == null
                        ? dossier.getLeadSource()
                        : dossier.getSource().name());
    }

    private static String type(Dossier dossier) {
        return DossierStatusCodes.effectiveCaseType(dossier.getCaseType());
    }

    static boolean isMandate(Dossier dossier) {
        return DossierWorkflowCatalog.MANDATE_CASE_TYPES.contains(type(dossier));
    }

    private static OpportunityEntity.Kind kind(Dossier dossier) {
        if (isMandate(dossier)) {
            return OpportunityEntity.Kind.MANDATE;
        }
        return switch (type(dossier)) {
            case "CRM_LEAD_RENT" -> OpportunityEntity.Kind.RENTAL;
            case DossierWorkflowCatalog.B2B_CASE_TYPE -> OpportunityEntity.Kind.B2B;
            default -> OpportunityEntity.Kind.PURCHASE;
        };
    }

    private static String mainRole(Dossier dossier) {
        return switch (kind(dossier)) {
            case MANDATE -> "OWNER";
            case RENTAL -> "TENANT";
            case B2B -> "PROSPECT";
            case PURCHASE -> "BUYER";
        };
    }

    /** Compte ouvert par ce statut : dès la signature pour un mandat, au gain pour le reste. */
    private static AccountEntity.Kind accountKind(Dossier dossier, String code) {
        return switch (kind(dossier)) {
            case MANDATE ->
                    "CRM_MANDATE_RENT".equals(type(dossier))
                            ? AccountEntity.Kind.MANAGEMENT
                            : AccountEntity.Kind.SALE;
            case B2B -> null;
            case RENTAL ->
                    DossierStatusCodes.CRM_CLOSED_WON.equals(code)
                            ? AccountEntity.Kind.TENANCY
                            : null;
            case PURCHASE ->
                    DossierStatusCodes.CRM_CLOSED_WON.equals(code)
                            ? AccountEntity.Kind.PURCHASE
                            : null;
        };
    }
}
