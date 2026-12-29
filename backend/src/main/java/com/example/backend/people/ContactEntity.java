package com.example.backend.people;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DealScope;
import com.example.backend.security.DossierScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** Personne connue de l'agence, indépendante de ses dossiers (ADR 0015). */
@Entity
@Table(name = "contact")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DealScope.CONTACT,
        deduceAliasInjectionPoints = false)
@EntityListeners(AuditingEntityListener.class)
public class ContactEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "societe_id")
    private Long societeId;

    @Column(name = "first_name", length = 120)
    private String firstName;

    @Column(name = "last_name", length = 120)
    private String lastName;

    @Column(name = "display_name", length = 255)
    private String displayName;

    @Column(name = "phone", length = 50)
    private String phone;

    @Column(name = "email", length = 255)
    private String email;

    /** Import qui a créé la personne, pour en montrer l'origine (SF-31, EX-QDD-032). */
    @Column(name = "import_job_id")
    private Long importJobId;

    public Long getImportJobId() {
        return importJobId;
    }

    public void setImportJobId(Long importJobId) {
        this.importJobId = importJobId;
    }

    /**
     * Carnet d'où vient la personne : {@code GOOGLE_CONTACTS} ou {@code MICROSOFT_CONTACTS} (SF-18)
     * ; nul pour une saisie ou un fichier.
     */
    @Column(name = "source", length = 30)
    private String source;

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    @Column(name = "address", length = 500)
    private String address;

    @Column(name = "archived_at")
    private LocalDateTime archivedAt;

    /** Nom réservé à celui qui l'a saisi, aux managers et à l'administrateur. */
    @Column(name = "confidential", nullable = false)
    private boolean confidential;

    public boolean isConfidential() {
        return confidential;
    }

    public void setConfidential(boolean confidential) {
        this.confidential = confidential;
    }

    public Long getId() {
        return id;
    }

    public Long getSocieteId() {
        return societeId;
    }

    public void setSocieteId(Long societeId) {
        this.societeId = societeId;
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

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getPhone() {
        return phone;
    }

    /** Enregistré au format international quand il se lit (SF-31, R-QDD-01). */
    public void setPhone(String phone) {
        this.phone = com.example.backend.owner.PhoneNumbers.canonical(phone);
    }

    public String getEmail() {
        return email;
    }

    /** Sans espaces autour ; comparé sans majuscules (SF-31, EX-QDD-011). */
    public void setEmail(String email) {
        this.email = email == null || email.isBlank() ? null : email.strip();
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public LocalDateTime getArchivedAt() {
        return archivedAt;
    }

    public void setArchivedAt(LocalDateTime archivedAt) {
        this.archivedAt = archivedAt;
    }
}
