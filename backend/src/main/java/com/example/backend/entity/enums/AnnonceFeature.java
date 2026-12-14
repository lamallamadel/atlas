package com.example.backend.entity.enums;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Équipements qu'une annonce peut déclarer. Le code (minuscules, sans accent) est ce qui est stocké
 * et échangé ; les libellés français sont côté écran. {@link #brainLabel} est le mot que le
 * matching du brain comprend (voir {@code brain/match/engine.py}).
 */
public enum AnnonceFeature {
    PARKING("parking", "parking"),
    ASCENSEUR("ascenseur", "ascenseur"),
    PISCINE("piscine", "piscine"),
    JARDIN("jardin", "jardin"),
    TERRASSE("terrasse", "terrasse"),
    BALCON("balcon", "balcon"),
    CLIMATISATION("climatisation", "climatisation"),
    CHAUFFAGE("chauffage", "chauffage"),
    CUISINE_EQUIPEE("cuisine_equipee", "cuisine équipée"),
    CONCIERGE("concierge", "concierge"),
    CHEMINEE("cheminee", "cheminée"),
    VUE_MER("vue_mer", "vue mer"),
    CAVE("cave", "cave"),
    DOUBLE_VITRAGE("double_vitrage", "double vitrage"),
    INTERNET("internet", "internet"),
    ACCES_PMR("acces_pmr", "accès PMR");

    /** États du bien (mêmes codes que le brain). */
    public static final Set<String> CONDITIONS =
            Set.of("neuf", "bon_etat", "a_rafraichir", "a_renover");

    private final String code;
    private final String brainLabel;

    AnnonceFeature(String code, String brainLabel) {
        this.code = code;
        this.brainLabel = brainLabel;
    }

    public String getCode() {
        return code;
    }

    public String getBrainLabel() {
        return brainLabel;
    }

    public static Optional<AnnonceFeature> fromCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(f -> f.code.equals(code.trim())).findFirst();
    }

    public static boolean isKnown(String code) {
        return fromCode(code).isPresent();
    }

    /** Libellés brain des codes connus (les inconnus sont ignorés). */
    public static List<String> brainLabels(List<String> codes) {
        if (codes == null) {
            return List.of();
        }
        return codes.stream()
                .map(AnnonceFeature::fromCode)
                .flatMap(Optional::stream)
                .map(AnnonceFeature::getBrainLabel)
                .collect(Collectors.toList());
    }
}
