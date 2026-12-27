package com.example.backend.entity;

import com.example.backend.deals.DossierIdentity;
import com.example.backend.entity.enums.PartiePrenanteRole;
import com.example.backend.security.DossierArchive;
import com.example.backend.security.DossierScope;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.Map;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.Formula;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "partie_prenante")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
// Un rôle terminé reste dans la table (ended_at) et n'est plus lu : la suppression le clôt.
@SQLRestriction("ended_at IS NULL AND " + DossierArchive.CHILD)
@SQLDelete(sql = "UPDATE partie_prenante SET ended_at = CURRENT_TIMESTAMP WHERE id = ?")
public class PartiePrenanteEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", updatable = false, nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "dossier_id", nullable = false)
    private Dossier dossier;

    /**
     * Personne qui tient ce rôle ; vide : celle du dossier, tant que son lead n'est pas qualifié.
     */
    @Column(name = "contact_id")
    private Long contactId;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "ended_at")
    private LocalDateTime endedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 50)
    private PartiePrenanteRole role;

    @Formula(DossierIdentity.PARTY_NAME)
    private String name;

    @Formula(DossierIdentity.PARTY_FIRST_NAME)
    private String firstName;

    @Formula(DossierIdentity.PARTY_LAST_NAME)
    private String lastName;

    @Formula(DossierIdentity.PARTY_EMAIL)
    private String email;

    @Formula(DossierIdentity.PARTY_PHONE)
    private String phone;

    @Formula(DossierIdentity.PARTY_ADDRESS)
    private String address;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "meta_json")
    private Map<String, Object> meta;

    public Long getContactId() {
        return contactId;
    }

    public void setContactId(Long contactId) {
        this.contactId = contactId;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(LocalDateTime startedAt) {
        this.startedAt = startedAt;
    }

    public LocalDateTime getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(LocalDateTime endedAt) {
        this.endedAt = endedAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Dossier getDossier() {
        return dossier;
    }

    public void setDossier(Dossier dossier) {
        this.dossier = dossier;
    }

    public PartiePrenanteRole getRole() {
        return role;
    }

    public void setRole(PartiePrenanteRole role) {
        this.role = role;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public Map<String, Object> getMeta() {
        return meta;
    }

    public void setMeta(Map<String, Object> meta) {
        this.meta = meta;
    }
}
