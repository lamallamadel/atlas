package com.example.backend.account;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

/**
 * Profil professionnel d'un membre d'agence : téléphone donné aux clients, présentation publique et
 * photo. L'identité (nom, e-mail de connexion) reste dans Keycloak.
 */
@Entity
@Table(name = "user_profile")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class UserProfileEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "phone", length = 32)
    private String phone;

    @Column(name = "bio", length = 600)
    private String bio;

    @Column(name = "photo_path", length = 500)
    private String photoPath;

    @Column(name = "photo_content_type", length = 64)
    private String photoContentType;

    public Long getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public String getPhotoPath() {
        return photoPath;
    }

    public void setPhotoPath(String photoPath) {
        this.photoPath = photoPath;
    }

    public String getPhotoContentType() {
        return photoContentType;
    }

    public void setPhotoContentType(String photoContentType) {
        this.photoContentType = photoContentType;
    }
}
