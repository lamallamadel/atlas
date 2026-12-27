package com.example.backend.closing;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DossierArchive;
import com.example.backend.security.DossierScope;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;

/** Une clause des « conditions particulières » du compromis, validée par l'agent. */
@Entity
@Table(name = "compromis_clause")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class CompromisClause extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dossier_id", nullable = false)
    private Long dossierId;

    @Column(name = "position", nullable = false)
    private Integer position;

    @Column(name = "text", nullable = false, length = 1500)
    private String text;

    /** Proposée par le LLM puis relue par l'agent (false : écrite à la main). */
    @Column(name = "ai_drafted", nullable = false)
    private boolean aiDrafted;

    public Long getId() {
        return id;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public void setDossierId(Long dossierId) {
        this.dossierId = dossierId;
    }

    public Integer getPosition() {
        return position;
    }

    public void setPosition(Integer position) {
        this.position = position;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public boolean isAiDrafted() {
        return aiDrafted;
    }

    public void setAiDrafted(boolean aiDrafted) {
        this.aiDrafted = aiDrafted;
    }
}
