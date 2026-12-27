package com.example.backend.closing;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DossierArchive;
import com.example.backend.security.DossierScope;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;

/**
 * Une condition suspensive ou une étape entre le compromis et l'acte : qui doit agir, pour quand,
 * où l'on en est, et les rappels envoyés au client.
 */
@Entity
@Table(name = "closing_condition")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class ClosingConditionEntity extends BaseEntity {

    public static final String PENDING = "PENDING";
    public static final String MET = "MET";
    public static final String WAIVED = "WAIVED";
    public static final String FAILED = "FAILED";

    public static final String BUYER = "BUYER";
    public static final String SELLER = "SELLER";
    public static final String AGENCY = "AGENCY";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dossier_id", nullable = false)
    private Long dossierId;

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "label", nullable = false, length = 200)
    private String label;

    @Column(name = "party", nullable = false, length = 16)
    private String party;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "position", nullable = false)
    private Integer position;

    @Column(name = "remind_client", nullable = false)
    private boolean remindClient;

    @Column(name = "last_reminder_at")
    private LocalDateTime lastReminderAt;

    @Column(name = "reminder_count", nullable = false)
    private int reminderCount;

    @Column(name = "reminder_issue", length = 32)
    private String reminderIssue;

    @Column(name = "task_id")
    private Long taskId;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "resolved_by", length = 255)
    private String resolvedBy;

    public Long getId() {
        return id;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public void setDossierId(Long dossierId) {
        this.dossierId = dossierId;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public String getParty() {
        return party;
    }

    public void setParty(String party) {
        this.party = party;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public void setDueDate(LocalDate dueDate) {
        this.dueDate = dueDate;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getPosition() {
        return position;
    }

    public void setPosition(Integer position) {
        this.position = position;
    }

    public boolean isRemindClient() {
        return remindClient;
    }

    public void setRemindClient(boolean remindClient) {
        this.remindClient = remindClient;
    }

    public LocalDateTime getLastReminderAt() {
        return lastReminderAt;
    }

    public void setLastReminderAt(LocalDateTime lastReminderAt) {
        this.lastReminderAt = lastReminderAt;
    }

    public int getReminderCount() {
        return reminderCount;
    }

    public void setReminderCount(int reminderCount) {
        this.reminderCount = reminderCount;
    }

    public String getReminderIssue() {
        return reminderIssue;
    }

    public void setReminderIssue(String reminderIssue) {
        this.reminderIssue = reminderIssue;
    }

    public Long getTaskId() {
        return taskId;
    }

    public void setTaskId(Long taskId) {
        this.taskId = taskId;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(LocalDateTime resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public String getResolvedBy() {
        return resolvedBy;
    }

    public void setResolvedBy(String resolvedBy) {
        this.resolvedBy = resolvedBy;
    }
}
