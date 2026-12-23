package com.example.backend.assistant;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

/** Message WhatsApp d'Atlas IA, sans son texte (voir V221). */
@Entity
@Table(name = "assistant_whatsapp_event")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AssistantWhatsAppEvent extends BaseEntity {

    public static final String RECU = "RECU";
    public static final String PAGE_A_ENVOYER = "PAGE_A_ENVOYER";
    public static final String PAGE_ENVOYEE = "PAGE_ENVOYEE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "kind", nullable = false, length = 20)
    private String kind;

    @Column(name = "provider_message_id")
    private String providerMessageId;

    @Column(name = "conversation_id")
    private Long conversationId;

    public Long getId() {
        return id;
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

    public String getProviderMessageId() {
        return providerMessageId;
    }

    public void setProviderMessageId(String providerMessageId) {
        this.providerMessageId = providerMessageId;
    }

    public Long getConversationId() {
        return conversationId;
    }

    public void setConversationId(Long conversationId) {
        this.conversationId = conversationId;
    }
}
