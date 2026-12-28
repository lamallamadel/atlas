package com.example.backend.meetings;

import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityManager;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Annonce ou dossier relié à une réunion : seuls sa sorte et son numéro sont gardés. Le titre se
 * relit avec les droits du lecteur (R-MTG-08) par une requête, que filtrent l'agence, « mes
 * dossiers » et l'archivage : un élément illisible rend un titre nul, jamais une erreur.
 */
@Component
class MeetingLinks {

    private final EntityManager em;

    MeetingLinks(EntityManager em) {
        this.em = em;
    }

    /** Relie l'élément demandé ; inchangé, il n'est pas relu. */
    void apply(Meeting m, String kind, Long id) {
        if (kind == null && id == null) {
            m.setLinkedKind(null);
            m.setLinkedId(null);
            return;
        }
        MeetingLinkKind wanted = kind(kind);
        if (wanted == null || id == null) {
            throw refused();
        }
        if (wanted == m.getLinkedKind() && Objects.equals(id, m.getLinkedId())) {
            return;
        }
        if (title(wanted, id) == null) {
            throw refused();
        }
        m.setLinkedKind(wanted);
        m.setLinkedId(id);
    }

    MeetingService.LinkView view(Meeting m) {
        return m.getLinkedKind() == null
                ? null
                : new MeetingService.LinkView(
                        m.getLinkedKind().name(),
                        m.getLinkedId(),
                        title(m.getLinkedKind(), m.getLinkedId()));
    }

    /** Titre lisible, ou {@code null} : hors des droits du lecteur. */
    private String title(MeetingLinkKind kind, Long id) {
        String query =
                switch (kind) {
                    case ANNONCE ->
                            "SELECT COALESCE(a.title, '') FROM Annonce a WHERE a.id = :id"
                                    + " AND a.orgId = :org";
                    case DOSSIER ->
                            "SELECT COALESCE(d.leadName, '') FROM Dossier d WHERE d.id = :id"
                                    + " AND d.orgId = :org";
                };
        return em.createQuery(query, String.class)
                .setParameter("id", id)
                .setParameter("org", TenantContext.getOrgId())
                .getResultStream()
                .findFirst()
                .map(
                        t ->
                                t.isBlank()
                                        ? (kind == MeetingLinkKind.DOSSIER ? "Dossier" : "Annonce")
                                                + " n° "
                                                + id
                                        : t)
                .orElse(null);
    }

    private static MeetingLinkKind kind(String value) {
        for (MeetingLinkKind k : MeetingLinkKind.values()) {
            if (k.name().equals(value)) {
                return k;
            }
        }
        return null;
    }

    private static ResponseStatusException refused() {
        return MeetingRules.refused(
                HttpStatus.BAD_REQUEST,
                "MEETING_LINK: cette annonce ou ce dossier est introuvable, ou hors de vos"
                        + " droits.");
    }
}
