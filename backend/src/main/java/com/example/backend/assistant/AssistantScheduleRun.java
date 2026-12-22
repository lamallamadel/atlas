package com.example.backend.assistant;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

/** Un envoi d'une tâche programmée, une seule fois par clé (jour, rendez-vous…). */
@Entity
@Table(name = "assistant_schedule_run")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AssistantScheduleRun extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "schedule_id", nullable = false)
    private Long scheduleId;

    @Column(name = "run_key", nullable = false, length = 100)
    private String runKey;

    @Column(name = "conversation_id")
    private Long conversationId;

    public Long getId() {
        return id;
    }

    public Long getScheduleId() {
        return scheduleId;
    }

    public void setScheduleId(Long scheduleId) {
        this.scheduleId = scheduleId;
    }

    public String getRunKey() {
        return runKey;
    }

    public void setRunKey(String runKey) {
        this.runKey = runKey;
    }

    public Long getConversationId() {
        return conversationId;
    }

    public void setConversationId(Long conversationId) {
        this.conversationId = conversationId;
    }
}
