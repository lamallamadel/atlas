package com.example.backend.people;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import org.hibernate.annotations.Filter;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** Campagne d'où viennent des leads (ADR 0015). */
@Entity
@Table(name = "campaign")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@EntityListeners(AuditingEntityListener.class)
public class CampaignEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "starts_on")
    private LocalDate startsOn;

    @Column(name = "ends_on")
    private LocalDate endsOn;

    /** Canal par lequel la campagne est menée ; vide pour une campagne d'avant V267. */
    @Enumerated(EnumType.STRING)
    @Column(name = "channel", length = 32)
    private CampaignChannel channel;

    /**
     * Objectif : le chiffre visé et le nombre à atteindre, tous deux renseignés ou tous deux vides.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "goal_metric", length = 16)
    private CampaignGoalMetric goalMetric;

    @Column(name = "goal_target")
    private Integer goalTarget;

    /** Budget prévu, en dirhams entiers ; seuls les managers et l'administrateur le lisent. */
    @Column(name = "budget")
    private Integer budget;

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public LocalDate getStartsOn() {
        return startsOn;
    }

    public void setStartsOn(LocalDate startsOn) {
        this.startsOn = startsOn;
    }

    public LocalDate getEndsOn() {
        return endsOn;
    }

    public void setEndsOn(LocalDate endsOn) {
        this.endsOn = endsOn;
    }

    public CampaignChannel getChannel() {
        return channel;
    }

    public void setChannel(CampaignChannel channel) {
        this.channel = channel;
    }

    public CampaignGoalMetric getGoalMetric() {
        return goalMetric;
    }

    public Integer getGoalTarget() {
        return goalTarget;
    }

    /** Pose l'objectif, ou le retire quand les deux valeurs sont vides. */
    public void setGoal(CampaignGoalMetric metric, Integer target) {
        this.goalMetric = metric;
        this.goalTarget = target;
    }

    public Integer getBudget() {
        return budget;
    }

    public void setBudget(Integer budget) {
        this.budget = budget;
    }
}
