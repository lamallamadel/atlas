package com.example.backend.owner;

import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Mot de passe oublié d'un propriétaire (docs/PLAN_AUTH_ONBOARDING.md, phase 2, décision 4) : son
 * identifiant est son téléphone et l'e-mail est facultatif, donc le lien par e-mail de Keycloak ne
 * suffit pas. Code par SMS (mêmes limites que l'inscription), puis nouveau mot de passe posé par
 * l'annuaire, qui ferme toutes les sessions du compte.
 *
 * <p>Le numéro ne révèle rien : la demande de code répond pareil qu'un compte existe ou non ; seul
 * un compte existant reçoit un code.
 */
@Service
public class OwnerPasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(OwnerPasswordResetService.class);
    private static final String PURPOSE = PhoneVerificationService.PURPOSE_OWNER_PASSWORD_RESET;

    private final PhoneVerificationService verification;
    private final OrganizationRepository organizations;
    private final OwnerDirectory directory;

    public OwnerPasswordResetService(
            PhoneVerificationService verification,
            OrganizationRepository organizations,
            OwnerDirectory directory) {
        this.verification = verification;
        this.organizations = organizations;
        this.directory = directory;
    }

    public record StartRequest(String phone) {}

    public record CompleteRequest(String phone, String code, String password) {}

    /**
     * Étape 1 : envoie un code si un compte propriétaire existe pour ce numéro. La réponse ne dit
     * pas s'il existe : un numéro sans compte passe par les mêmes limites (même 429), et un envoi
     * en échec répond comme un envoi réussi.
     */
    public void start(StartRequest request, String ipAddress) {
        String phone = phone(request.phone());
        if (owner(phone).isEmpty()) {
            log.info("Mot de passe oublié : aucun compte pour {}", PhoneNumbers.mask(phone));
            verification.recordWithoutSending(phone, PURPOSE, ipAddress);
            return;
        }
        try {
            verification.send(phone, PURPOSE, ipAddress);
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().value() == HttpStatus.TOO_MANY_REQUESTS.value()) {
                throw e;
            }
            notSent(phone, ipAddress, e);
        } catch (RuntimeException e) {
            notSent(phone, ipAddress, e);
        }
    }

    /** Envoi en échec : la demande compte quand même, comme pour un numéro sans compte. */
    private void notSent(String phone, String ipAddress, RuntimeException cause) {
        log.warn("Mot de passe oublié : code non envoyé à {}", PhoneNumbers.mask(phone), cause);
        verification.recordWithoutSending(phone, PURPOSE, ipAddress);
    }

    /**
     * Étape 2 : règles du mot de passe vérifiées d'abord (un refus ne consomme pas le code), puis le
     * code, puis l'annuaire. Pas de transaction englobante : un essai raté du code reste compté.
     */
    public void complete(CompleteRequest request) {
        String phone = phone(request.phone());
        OwnerPasswords.check(request.password(), phone.substring(1), null);
        verification.verify(phone, PURPOSE, request.code());
        // Code juste mais compte disparu entre-temps : même réponse qu'un code faux.
        OrganizationEntity org =
                owner(phone)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.BAD_REQUEST,
                                                "OTP_INVALID: code incorrect ou expiré."));
        directory.resetPassword(org.getOwnerUserId(), request.password());
        log.info(
                "Mot de passe propriétaire remplacé par SMS : org={}, téléphone={}",
                org.getOrgId(),
                PhoneNumbers.mask(phone));
    }

    private Optional<OrganizationEntity> owner(String phone) {
        return organizations
                .findFirstByOwnerPhone(phone)
                .filter(o -> o.isOwner() && o.getOwnerUserId() != null && !o.isSuspended());
    }

    private static String phone(String raw) {
        return PhoneNumbers.normalize(raw)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "PHONE_INVALID: numéro de téléphone invalide."));
    }
}
