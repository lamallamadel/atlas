package com.example.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Signature d'une partie sur le document du mandat, avec ses preuves (loi 43-20 : méthode, niveau,
 * empreinte approuvée, horodatage). Inter-organisations, à travers {@code MandateSignatureService}.
 */
@Entity
@Table(name = "mandate_signature")
public class MandateSignatureEntity {

    public static final String ROLE_OWNER = "OWNER";
    public static final String ROLE_AGENCY = "AGENCY";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "document_id", nullable = false, updatable = false)
    private Long documentId;

    @Column(name = "mandate_id", nullable = false, updatable = false)
    private Long mandateId;

    @Column(name = "signer_role", nullable = false, updatable = false, length = 16)
    private String signerRole;

    @Column(name = "signer_org_id", nullable = false, updatable = false)
    private String signerOrgId;

    @Column(name = "signer_user_id", updatable = false)
    private String signerUserId;

    @Column(name = "signer_name", updatable = false)
    private String signerName;

    @Column(name = "signer_phone_masked", updatable = false, length = 32)
    private String signerPhoneMasked;

    @Column(name = "method", nullable = false, updatable = false, length = 32)
    private String method;

    @Column(name = "signature_level", nullable = false, updatable = false, length = 16)
    private String signatureLevel;

    @Column(name = "otp_channel", updatable = false, length = 16)
    private String otpChannel;

    @Column(name = "provider", updatable = false, length = 64)
    private String provider;

    @Column(name = "provider_reference", updatable = false)
    private String providerReference;

    @Column(name = "consent_text", nullable = false, updatable = false, length = 1000)
    private String consentText;

    @Column(name = "document_sha256", nullable = false, updatable = false, length = 64)
    private String documentSha256;

    @Column(name = "ip_address", updatable = false, length = 64)
    private String ipAddress;

    @Column(name = "user_agent", updatable = false, length = 500)
    private String userAgent;

    @Column(name = "signed_at", nullable = false, updatable = false)
    private LocalDateTime signedAt;

    public Long getId() {
        return id;
    }

    public Long getDocumentId() {
        return documentId;
    }

    public void setDocumentId(Long documentId) {
        this.documentId = documentId;
    }

    public Long getMandateId() {
        return mandateId;
    }

    public void setMandateId(Long mandateId) {
        this.mandateId = mandateId;
    }

    public String getSignerRole() {
        return signerRole;
    }

    public void setSignerRole(String signerRole) {
        this.signerRole = signerRole;
    }

    public String getSignerOrgId() {
        return signerOrgId;
    }

    public void setSignerOrgId(String signerOrgId) {
        this.signerOrgId = signerOrgId;
    }

    public String getSignerUserId() {
        return signerUserId;
    }

    public void setSignerUserId(String signerUserId) {
        this.signerUserId = signerUserId;
    }

    public String getSignerName() {
        return signerName;
    }

    public void setSignerName(String signerName) {
        this.signerName = signerName;
    }

    public String getSignerPhoneMasked() {
        return signerPhoneMasked;
    }

    public void setSignerPhoneMasked(String signerPhoneMasked) {
        this.signerPhoneMasked = signerPhoneMasked;
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public String getSignatureLevel() {
        return signatureLevel;
    }

    public void setSignatureLevel(String signatureLevel) {
        this.signatureLevel = signatureLevel;
    }

    public String getOtpChannel() {
        return otpChannel;
    }

    public void setOtpChannel(String otpChannel) {
        this.otpChannel = otpChannel;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public void setProviderReference(String providerReference) {
        this.providerReference = providerReference;
    }

    public String getConsentText() {
        return consentText;
    }

    public void setConsentText(String consentText) {
        this.consentText = consentText;
    }

    public String getDocumentSha256() {
        return documentSha256;
    }

    public void setDocumentSha256(String documentSha256) {
        this.documentSha256 = documentSha256;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent;
    }

    public LocalDateTime getSignedAt() {
        return signedAt;
    }

    public void setSignedAt(LocalDateTime signedAt) {
        this.signedAt = signedAt;
    }
}
