package com.example.backend.entity;

import com.example.backend.entity.enums.AnnonceStatus;
import java.util.Map;
import java.util.Objects;

/** Doublon et risque de fraude d'une annonce, et validation de ces signaux par un manager. */
public final class TrustSignals {

    public static final String META_TRUST_OVERRIDE = "trustOverride";

    private TrustSignals() {}

    private record Signals(String fraudStatut, Long duplicateOfId, String duplicateStatut) {
        boolean fraud() {
            return "SUSPECT".equals(fraudStatut) || "FRAUDULEUX".equals(fraudStatut);
        }

        boolean duplicate() {
            return duplicateStatut != null && duplicateOfId != null;
        }
    }

    private static Signals of(Annonce a) {
        return new Signals(a.getFraudStatut(), a.getDuplicateOfId(), a.getDuplicateStatut());
    }

    public static boolean fraud(Annonce a) {
        return of(a).fraud();
    }

    public static boolean duplicate(Annonce a) {
        return of(a).duplicate();
    }

    /** Valeur de {@code to_check} : une annonce archivée n'est plus à vérifier. */
    static boolean toCheck(Annonce a) {
        return toCheck(a, of(a));
    }

    /** Même règle, avec des résultats d'analyse que l'annonce ne porte pas encore. */
    public static boolean toCheck(Annonce a, AnnonceAnalysis row) {
        return toCheck(
                a,
                new Signals(row.getFraudStatut(), row.getDuplicateOfId(), row.getDuplicateStatut()));
    }

    private static boolean toCheck(Annonce a, Signals s) {
        return a.getStatus() != AnnonceStatus.ARCHIVED && unreviewed(a, s);
    }

    public static boolean any(Annonce a) {
        return fraud(a) || duplicate(a);
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> override(Annonce a) {
        Object o = a.getMeta() == null ? null : a.getMeta().get(META_TRUST_OVERRIDE);
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }

    /**
     * Un signal est présent et n'a pas été validé : la validation vaut pour les signaux du moment,
     * un autre doublon ou un risque devenu plus fort redemande une vérification.
     */
    public static boolean unreviewed(Annonce a) {
        return unreviewed(a, of(a));
    }

    private static boolean unreviewed(Annonce a, Signals s) {
        if (!s.fraud() && !s.duplicate()) {
            return false;
        }
        Map<String, Object> o = override(a);
        if (o == null) {
            return true;
        }
        boolean duplicateSeen =
                !s.duplicate()
                        || (Objects.equals(asLong(o.get("duplicateOfId")), s.duplicateOfId())
                                && atLeast(
                                        o.get("duplicateStatut"),
                                        s.duplicateStatut(),
                                        "DOUBLON_CERTAIN"));
        boolean fraudSeen =
                !s.fraud()
                        || (o.get("fraudStatut") != null
                                && !"SAIN".equals(o.get("fraudStatut"))
                                && atLeast(o.get("fraudStatut"), s.fraudStatut(), "FRAUDULEUX"));
        return !(duplicateSeen && fraudSeen);
    }

    /** Le niveau validé couvre le niveau actuel ({@code strongest} est le plus grave des deux). */
    private static boolean atLeast(Object reviewed, String current, String strongest) {
        return !strongest.equals(current) || strongest.equals(reviewed);
    }

    private static Long asLong(Object o) {
        return o instanceof Number n ? n.longValue() : null;
    }
}
