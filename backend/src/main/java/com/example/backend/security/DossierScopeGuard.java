package com.example.backend.security;

import com.example.backend.closing.ClosingConditionEntity;
import com.example.backend.deals.AccountEntity;
import com.example.backend.deals.ContactOpportunityEntity;
import com.example.backend.deals.OpportunityEntity;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.AuditEventEntity;
import com.example.backend.entity.CommentThreadEntity;
import com.example.backend.entity.ConsentEventEntity;
import com.example.backend.entity.ConsentRequest;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.ConversationStateEntity;
import com.example.backend.entity.DocumentEntity;
import com.example.backend.entity.DocumentWorkflowEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.DossierStatusHistory;
import com.example.backend.entity.LeadActivity;
import com.example.backend.entity.LeadConversationEntity;
import com.example.backend.entity.LeadScore;
import com.example.backend.entity.MLPrediction;
import com.example.backend.entity.MessageEntity;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.PartiePrenanteEntity;
import com.example.backend.entity.SignatureRequestEntity;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.VisitProposalEntity;
import com.example.backend.entity.WorkflowTransition;
import com.example.backend.learning.DossierOutcomeEntity;
import com.example.backend.learning.NextActionSignalEntity;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.CustomerContactEntity;
import com.example.backend.people.CustomerEntity;
import com.example.backend.people.LeadEntity;
import com.example.backend.visits.VisitBookingEntity;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostLoadEvent;
import org.hibernate.event.spi.PostLoadEventListener;
import org.hibernate.event.spi.PreInsertEvent;
import org.hibernate.event.spi.PreInsertEventListener;
import org.hibernate.proxy.HibernateProxy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Second rempart du périmètre « mes dossiers » ({@link DossierScope}) : le filtre Hibernate ne
 * s'applique pas au chargement par identifiant ({@code findById}). Ce garde-fou refuse donc, pour
 * un agent restreint, tout dossier hors périmètre chargé en mémoire, tout élément rattaché à un tel
 * dossier, et toute création d'élément sur un tel dossier. Le refus est un 404, comme entre
 * agences, pour ne pas révéler l'existence du dossier.
 *
 * <p>{@link #GUARDED} est exactement la liste des entités qui portent le filtre {@link
 * DossierScope#FILTER} (vérifié par un test). Volontairement absentes : les notifications
 * (adressées à un utilisateur), les réservations de lots (stock partagé de l'agence) et les objets
 * du portail client.
 */
@Component
public class DossierScopeGuard implements PostLoadEventListener, PreInsertEventListener {

    public static final Set<Class<?>> GUARDED =
            Set.of(
                    ActivityEntity.class,
                    AnnonceDossierMatch.class,
                    AppointmentEntity.class,
                    AuditEventEntity.class,
                    CommentThreadEntity.class,
                    ConsentRequest.class,
                    ConversationStateEntity.class,
                    DocumentEntity.class,
                    DocumentWorkflowEntity.class,
                    DossierStatusHistory.class,
                    DossierOutcomeEntity.class,
                    NextActionSignalEntity.class,
                    ClosingConditionEntity.class,
                    VisitBookingEntity.class,
                    LeadActivity.class,
                    LeadConversationEntity.class,
                    LeadScore.class,
                    MLPrediction.class,
                    MessageEntity.class,
                    OutboundMessageEntity.class,
                    PartiePrenanteEntity.class,
                    SignatureRequestEntity.class,
                    TaskEntity.class,
                    VisitProposalEntity.class,
                    com.example.backend.workflow.approval.StatusChangeRequest.class,
                    com.example.backend.voice.VoiceCall.class,
                    com.example.backend.closing.CompromisClause.class,
                    com.example.backend.assistant.AssistantAction.class,
                    com.example.backend.ai.AiProposal.class,
                    com.example.backend.followup.FollowUpPlan.class,
                    com.example.backend.pieces.DossierPieceSeenEntity.class,
                    com.example.backend.dossierfinance.DossierFinanceEntity.class,
                    com.example.backend.dossiermandate.DossierMandateEstimateEntity.class,
                    com.example.backend.dossiermandate.DossierMandateFeeEntity.class,
                    com.example.backend.dossiermandate.DossierRetainedCandidateEntity.class,
                    WorkflowTransition.class);

    /** Personnes, clients, comptes et ce qui peut n'avoir aucun dossier (ADR 0015). */
    public static final Map<Class<?>, Linked> LINKED =
            Map.ofEntries(
                    Map.entry(LeadEntity.class, new Linked("lead", DealScope.LEAD)),
                    Map.entry(ContactEntity.class, new Linked("contact", DealScope.CONTACT)),
                    Map.entry(CustomerEntity.class, new Linked("customer", DealScope.CUSTOMER)),
                    Map.entry(
                            CustomerContactEntity.class,
                            new Linked("customer_contact", DealScope.CUSTOMER_CHILD)),
                    Map.entry(
                            OpportunityEntity.class,
                            new Linked("opportunity", DealScope.OPPORTUNITY)),
                    Map.entry(
                            AccountEntity.class,
                            new Linked("account", DealScope.OPPORTUNITY_CHILD)),
                    Map.entry(
                            ContactOpportunityEntity.class,
                            new Linked("contact_opportunity", DealScope.OPPORTUNITY_CHILD)),
                    Map.entry(
                            ConsentementEntity.class,
                            new Linked("consentement", DealScope.CONSENT)),
                    Map.entry(
                            ConsentEventEntity.class,
                            new Linked("consentement_event", DealScope.CONSENT_EVENT)),
                    Map.entry(
                            com.example.backend.accounting.ManagementContract.class,
                            new Linked("management_contract", DealScope.ACCOUNT_CHILD)),
                    Map.entry(
                            com.example.backend.accounting.FeeInvoiceRequest.class,
                            new Linked("fee_invoice_request", DealScope.FEE_REQUEST)),
                    Map.entry(
                            com.example.backend.accounting.FeeInvoiceLine.class,
                            new Linked("fee_invoice_line", DealScope.FEE_CHILD)),
                    Map.entry(
                            com.example.backend.accounting.FeePayment.class,
                            new Linked("fee_payment", DealScope.FEE_CHILD)));

    public record Linked(String table, String condition) {}

    private static final ClassValue<Function<Object, Long>> DOSSIER_ID =
            new ClassValue<>() {
                @Override
                protected Function<Object, Long> computeValue(Class<?> type) {
                    return dossierIdReader(type);
                }
            };

    private final JdbcTemplate jdbcTemplate;
    private final EntityManagerFactory entityManagerFactory;

    public DossierScopeGuard(JdbcTemplate jdbcTemplate, EntityManagerFactory entityManagerFactory) {
        this.jdbcTemplate = jdbcTemplate;
        this.entityManagerFactory = entityManagerFactory;
    }

    @PostConstruct
    void register() {
        EventListenerRegistry registry =
                entityManagerFactory
                        .unwrap(SessionFactoryImplementor.class)
                        .getServiceRegistry()
                        .getService(EventListenerRegistry.class);
        registry.appendListeners(EventType.POST_LOAD, this);
        registry.appendListeners(EventType.PRE_INSERT, this);
    }

    @Override
    public void onPostLoad(PostLoadEvent event) {
        if (DossierScope.isRestricted()) {
            check(event.getEntity());
            checkLinked(event.getEntity(), event.getId());
        }
    }

    private void checkLinked(Object entity, Object id) {
        Linked linked = entity == null ? null : LINKED.get(entity.getClass());
        if (linked == null) {
            return;
        }
        Integer visible =
                new NamedParameterJdbcTemplate(jdbcTemplate)
                        .queryForObject(
                                "SELECT COUNT(*) FROM "
                                        + linked.table()
                                        + " x WHERE x.id = :id AND "
                                        + linked.condition().replace("{alias}", "x"),
                                Map.of("id", id, DossierScope.PARAM, DossierScope.userId()),
                                Integer.class);
        if (visible == null || visible == 0) {
            throw notFound();
        }
    }

    @Override
    public boolean onPreInsert(PreInsertEvent event) {
        // Un dossier créé par l'agent lui est assigné : seuls ses éléments rattachés sont vérifiés.
        if (DossierScope.isRestricted() && !(event.getEntity() instanceof Dossier)) {
            check(event.getEntity());
        }
        return false;
    }

    void check(Object entity) {
        if (entity instanceof Dossier dossier) {
            if (!DossierScope.isVisibleAssignee(dossier.getAssignedTo())) {
                throw notFound();
            }
            DossierScope.remember(dossier.getId(), true);
            return;
        }
        if (entity == null || !GUARDED.contains(entity.getClass())) {
            return;
        }
        Long dossierId = DOSSIER_ID.get(entity.getClass()).apply(entity);
        if (dossierId != null && !isVisible(dossierId)) {
            throw notFound();
        }
    }

    private boolean isVisible(Long dossierId) {
        Boolean known = DossierScope.memo(dossierId);
        if (known != null) {
            return known;
        }
        List<String> assignees =
                jdbcTemplate.queryForList(
                        "SELECT assigned_to FROM dossier WHERE id = ?", String.class, dossierId);
        // Dossier inexistant : on laisse le traitement normal répondre.
        boolean visible = assignees.isEmpty() || DossierScope.isVisibleAssignee(assignees.get(0));
        DossierScope.remember(dossierId, visible);
        return visible;
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Dossier introuvable");
    }

    /**
     * {@code getDossierId()} s'il existe, sinon l'identifiant de {@code getDossier()}, sinon {@code
     * getEntityId()} quand {@code getEntityType()} vaut {@code DOSSIER}.
     */
    static Function<Object, Long> dossierIdReader(Class<?> type) {
        Method byId = findGetter(type, "getDossierId");
        if (byId != null && Long.class.equals(byId.getReturnType())) {
            return entity -> (Long) invoke(byId, entity);
        }
        Method byRelation = findGetter(type, "getDossier");
        if (byRelation != null && Dossier.class.isAssignableFrom(byRelation.getReturnType())) {
            return entity -> {
                Object dossier = invoke(byRelation, entity);
                if (dossier instanceof HibernateProxy proxy) {
                    return (Long) proxy.getHibernateLazyInitializer().getIdentifier();
                }
                return dossier == null ? null : ((Dossier) dossier).getId();
            };
        }
        Method entityType = findGetter(type, "getEntityType");
        Method entityId = findGetter(type, "getEntityId");
        if (entityType != null && entityId != null && Long.class.equals(entityId.getReturnType())) {
            return entity -> {
                Object kind = invoke(entityType, entity);
                return kind != null && "DOSSIER".equals(String.valueOf(kind))
                        ? (Long) invoke(entityId, entity)
                        : null;
            };
        }
        throw new IllegalStateException(type.getName() + " n'expose pas son dossier");
    }

    private static Method findGetter(Class<?> type, String name) {
        try {
            return type.getMethod(name);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static Object invoke(Method method, Object target) {
        try {
            return method.invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
