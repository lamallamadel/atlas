package com.example.backend.entity;

import java.util.Map;
import java.util.Objects;

/** Doublon et risque de fraude d'une annonce, et validation de ces signaux par un manager. */
public final class TrustSignals {

    public static final String META_TRUST_OVERRIDE = "trustOverride";

    private TrustSignals() {}

    public static boolean fraud(Annonce a) {
        return "SUSPECT".equals(a.getFraudStatut()) || "FRAUDULEUX".equals(a.getFraudStatut());
    }

    public static boolean duplicate(Annonce a) {
        return a.getDuplicateStatut() != null && a.getDuplicateOfId() != null;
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
        if (!any(a)) {
            return false;
        }
        Map<String, Object> o = override(a);
        if (o == null) {
            return true;
        }
        boolean duplicateSeen =
                !duplicate(a)
                        || (Objects.equals(asLong(o.get("duplicateOfId")), a.getDuplicateOfId())
                                && atLeast(
                                        o.get("duplicateStatut"),
                                        a.getDuplicateStatut(),
                                        "DOUBLON_CERTAIN"));
        boolean fraudSeen =
                !fraud(a)
                        || (o.get("fraudStatut") != null
                                && !"SAIN".equals(o.get("fraudStatut"))
                                && atLeast(o.get("fraudStatut"), a.getFraudStatut(), "FRAUDULEUX"));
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
