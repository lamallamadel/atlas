package com.example.backend.people;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Filter;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Relance envoyée aux contacts d'une campagne (V268) : sa date est celle de sa création. Le détail
 * de chaque message reste dans le dossier du client.
 */
@Entity
@Table(name = "campaign_send")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@EntityListeners(AuditingEntityListener.class)
public class CampaignSendEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(name = "language", nullable = false, updatable = false, length = 8)
    private String language;

    /** Messages mis en envoi. */
    @Column(name = "queued", nullable = false, updatable = false)
    private int queued;

    /** Messages refusés au moment de l'envoi. */
    @Column(name = "refused", nullable = false, updatable = false)
    private int refused;

    @Column(name = "sent_by_name", updatable = false, length = 255)
    private String sentByName;

    protected CampaignSendEntity() {}

    public CampaignSendEntity(
            String orgId,
            Long campaignId,
            String language,
            int queued,
            int refused,
            String sentByName) {
        setOrgId(orgId);
        this.campaignId = campaignId;
        this.language = language;
        this.queued = queued;
        this.refused = refused;
        this.sentByName = sentByName;
    }

    public Long getId() {
        return id;
    }

    public Long getCampaignId() {
        return campaignId;
    }

    public String getLanguage() {
        return language;
    }

    public int getQueued() {
        return queued;
    }

    public int getRefused() {
        return refused;
    }

    public String getSentByName() {
        return sentByName;
    }
}
