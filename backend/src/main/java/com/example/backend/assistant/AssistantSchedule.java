package com.example.backend.assistant;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/** Tâche programmée d'un utilisateur ; elle n'existe que si la personne l'a activée une fois. */
@Entity
@Table(name = "assistant_schedule")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AssistantSchedule extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "user_name")
    private String userName;

    @Column(name = "user_email")
    private String userEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 20)
    private AssistantScheduleKind kind;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "email_enabled", nullable = false)
    private boolean emailEnabled = true;

    /** Aussi par WhatsApp, une fois le numéro relié (étape 5c). */
    @Column(name = "whatsapp_enabled", nullable = false)
    private boolean whatsappEnabled;

    public boolean isWhatsappEnabled() {
        return whatsappEnabled;
    }

    public void setWhatsappEnabled(boolean whatsappEnabled) {
        this.whatsappEnabled = whatsappEnabled;
    }

    @Column(name = "last_run_at")
    private LocalDateTime lastRunAt;

    public Long getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public void setUserEmail(String userEmail) {
        this.userEmail = userEmail;
    }

    public AssistantScheduleKind getKind() {
        return kind;
    }

    public void setKind(AssistantScheduleKind kind) {
        this.kind = kind;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEmailEnabled() {
        return emailEnabled;
    }

    public void setEmailEnabled(boolean emailEnabled) {
        this.emailEnabled = emailEnabled;
    }

    public LocalDateTime getLastRunAt() {
        return lastRunAt;
    }

    public void setLastRunAt(LocalDateTime lastRunAt) {
        this.lastRunAt = lastRunAt;
    }
}
