package com.example.backend.assistant;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DossierArchive;
import com.example.backend.security.DossierScope;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;

/**
 * Action proposée par l'assistant, montrée en carte. Elle n'est faite qu'au clic « Confirmer » de
 * son auteur, par la route habituelle ; jusque-là rien ne bouge.
 */
@Entity
@Table(name = "assistant_action")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class AssistantAction extends BaseEntity {

    public static final String WHATSAPP = "WHATSAPP";
    public static final String TACHE = "TACHE";
    public static final String RENDEZ_VOUS = "RENDEZ_VOUS";
    public static final String STATUT = "STATUT";

    public static final String PROPOSEE = "PROPOSEE";
    public static final String FAITE = "FAITE";
    public static final String ANNULEE = "ANNULEE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    @Column(name = "message_id", nullable = false)
    private Long messageId;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "kind", nullable = false, length = 20)
    private String kind;

    @Column(name = "dossier_id")
    private Long dossierId;

    @Column(name = "payload", nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Column(name = "summary", nullable = false, length = 300)
    private String summary;

    @Column(name = "status", nullable = false, length = 16)
    private String status = PROPOSEE;

    @Column(name = "outcome", length = 500)
    private String outcome;

    @Column(name = "link", length = 200)
    private String link;

    public Long getId() {
        return id;
    }

    public Long getConversationId() {
        return conversationId;
    }

    public void setConversationId(Long conversationId) {
        this.conversationId = conversationId;
    }

    public Long getMessageId() {
        return messageId;
    }

    public void setMessageId(Long messageId) {
        this.messageId = messageId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public void setDossierId(Long dossierId) {
        this.dossierId = dossierId;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public String getLink() {
        return link;
    }

    public void setLink(String link) {
        this.link = link;
    }
}
