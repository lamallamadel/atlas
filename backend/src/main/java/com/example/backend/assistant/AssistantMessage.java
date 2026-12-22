package com.example.backend.assistant;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;

/**
 * Message d'une conversation : celui de l'utilisateur ({@code USER}) ou la réponse ({@code
 * ASSISTANT}).
 */
@Entity
@Table(name = "assistant_message")
@org.hibernate.annotations.Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AssistantMessage extends BaseEntity {

    public static final String USER = "USER";
    public static final String ASSISTANT = "ASSISTANT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id", nullable = false)
    private Long conversationId;

    @Column(name = "role", nullable = false, length = 16)
    private String role;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    /** Outils consultés pour cette réponse, séparés par des virgules. */
    @Column(name = "tools", length = 500)
    private String tools;

    /**
     * Pièces jointes de la question, sans leur contenu : une par ligne, {@code type|taille|nom}
     * (type PDF ou PHOTO).
     */
    @Column(name = "attachments", length = 2000)
    private String attachments;

    public String getAttachments() {
        return attachments;
    }

    public void setAttachments(String attachments) {
        this.attachments = attachments;
    }

    public Long getId() {
        return id;
    }

    public Long getConversationId() {
        return conversationId;
    }

    public void setConversationId(Long conversationId) {
        this.conversationId = conversationId;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getTools() {
        return tools;
    }

    public void setTools(String tools) {
        this.tools = tools;
    }
}
