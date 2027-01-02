package com.example.backend.followup;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/**
 * Une étape d'un plan de suivi : un message, son canal, l'accord du client qui le permet et le
 * modèle dont vient son texte. Toujours lue après son plan, qui porte « mes dossiers ».
 */
@Entity
@Table(name = "follow_up_step")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class FollowUpStep extends BaseEntity {

    /** Suite de la demande du client : accord « suivi de la demande ». */
    public static final String FOLLOW_UP = "FOLLOW_UP";

    /** Autres biens : accord de prospection (R-AGT-15). */
    public static final String OTHER_LISTINGS = "OTHER_LISTINGS";

    public static final String PLANNED = "PLANNED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_id", nullable = false)
    private Long planId;

    @Column(name = "position", nullable = false)
    private int position;

    @Column(name = "delay_days", nullable = false)
    private int delayDays;

    @Column(name = "due_at")
    private LocalDateTime dueAt;

    @Column(name = "channel", nullable = false, length = 16)
    private String channel;

    @Column(name = "category", nullable = false, length = 16)
    private String category;

    @Column(name = "template_name", nullable = false)
    private String templateName;

    @Column(name = "text", nullable = false, columnDefinition = "TEXT")
    private String text;

    @Column(name = "status", nullable = false, length = 16)
    private String status = PLANNED;

    @Column(name = "outbound_message_id")
    private Long outboundMessageId;

    @Column(name = "postponed", nullable = false)
    private int postponed;

    void schedule(LocalDateTime due) {
        dueAt = due;
    }

    void queued(Long outbound) {
        outboundMessageId = outbound;
    }

    void finish(String state) {
        status = state;
    }

    void delay(LocalDateTime next) {
        if (postponed >= 2) {
            status = "SKIPPED";
            return;
        }
        postponed++;
        status = "POSTPONED";
        dueAt = next;
        outboundMessageId = null;
    }

    public Long getId() {
        return id;
    }

    public Long getPlanId() {
        return planId;
    }

    public void setPlanId(Long planId) {
        this.planId = planId;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public int getDelayDays() {
        return delayDays;
    }

    public void setDelayDays(int delayDays) {
        this.delayDays = delayDays;
    }

    public LocalDateTime getDueAt() {
        return dueAt;
    }

    public String getChannel() {
        return channel;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getTemplateName() {
        return templateName;
    }

    public void setTemplateName(String templateName) {
        this.templateName = templateName;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public String getStatus() {
        return status;
    }

    public Long getOutboundMessageId() {
        return outboundMessageId;
    }

    public int getPostponed() {
        return postponed;
    }
}
