package com.example.backend.assistant;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

/** Conversation d'un utilisateur avec Atlas IA ; lisible par son seul auteur. */
@Entity
@Table(name = "assistant_conversation")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AssistantConversation extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    public Long getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }
}
