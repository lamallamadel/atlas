package com.example.backend.mandate;

import java.util.List;

/**
 * Prestataire de signature électronique externe pour le mandat (signature avancée ou qualifiée au
 * sens de la loi n° 43-20), à brancher plus tard.
 *
 * <p>Aucune implémentation n'est fournie : le choix du prestataire (prestataire agréé par la DGSSI
 * pour une signature qualifiée, ou le module DocuSign déjà présent dans le dépôt pour une signature
 * avancée) demande un contrat et un compte. Tant qu'aucun bean ne l'implémente, Atlas propose la
 * signature électronique simple de {@link MandateSignatureService}.
 *
 * <p>Contrat attendu d'une implémentation : le prestataire reçoit exactement le document dont
 * l'empreinte figure dans {@code mandate_document.content_sha256}, et renvoie le document signé
 * avec ses preuves ; Atlas enregistre une ligne {@code mandate_signature} par signataire avec la
 * méthode {@code PROVIDER}, le niveau et la référence du prestataire.
 */
public interface ExternalSignatureProvider {

    enum Level {
        ADVANCED,
        QUALIFIED
    }

    /** Signataire transmis au prestataire. */
    record Signer(String role, String name, String phone, String email) {}

    /**
     * Enveloppe créée chez le prestataire ; {@code signingUrls} par rôle si le prestataire en
     * donne.
     */
    record Envelope(String reference, java.util.Map<String, String> signingUrls) {}

    /** État d'un signataire chez le prestataire. */
    record SignerStatus(String role, boolean signed, java.time.Instant signedAt) {}

    /** Nom court du prestataire, enregistré dans {@code mandate_signature.provider}. */
    String name();

    /** Niveau de signature que le prestataire délivre réellement (vérifié contractuellement). */
    Level level();

    /** Envoie le document HTML figé (et son empreinte) à signer par les signataires. */
    Envelope createEnvelope(
            Long mandateId, String documentHtml, String documentSha256, List<Signer> signers);

    /** État courant de chaque signataire. */
    List<SignerStatus> status(String reference);

    /** Document signé tel que délivré par le prestataire (souvent un PDF scellé). */
    byte[] signedDocument(String reference);
}
