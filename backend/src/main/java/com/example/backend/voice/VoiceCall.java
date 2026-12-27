package com.example.backend.voice;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DossierArchive;
import com.example.backend.security.DossierScope;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;

/** Appel lancé par Atlas depuis un dossier (le téléphone de l'agent, puis celui du client). */
@Entity
@Table(name = "voice_call")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class VoiceCall extends BaseEntity {

    /** Le téléphone de l'agent sonne. */
    public static final String RINGING_AGENT = "RINGING_AGENT";

    /** L'agent a décroché, le client est appelé. */
    public static final String CONNECTING = "CONNECTING";

    public static final String ENDED = "ENDED";

    /** L'agent n'a pas décroché : rien n'est noté. */
    public static final String AGENT_UNREACHED = "AGENT_UNREACHED";

    public static final String FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dossier_id", nullable = false)
    private Long dossierId;

    @Column(name = "agent_id", nullable = false)
    private String agentId;

    @Column(name = "token", nullable = false, length = 64)
    private String token;

    @Column(name = "provider_call_sid", length = 64)
    private String providerCallSid;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "outcome", length = 20)
    private String outcome;

    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    @Column(name = "activity_id")
    private Long activityId;

    public Long getId() {
        return id;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public void setDossierId(Long v) {
        this.dossierId = v;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String v) {
        this.agentId = v;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String v) {
        this.token = v;
    }

    public String getProviderCallSid() {
        return providerCallSid;
    }

    public void setProviderCallSid(String v) {
        this.providerCallSid = v;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String v) {
        this.status = v;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String v) {
        this.outcome = v;
    }

    public Integer getDurationSeconds() {
        return durationSeconds;
    }

    public void setDurationSeconds(Integer v) {
        this.durationSeconds = v;
    }

    public Long getActivityId() {
        return activityId;
    }

    public void setActivityId(Long v) {
        this.activityId = v;
    }
}
