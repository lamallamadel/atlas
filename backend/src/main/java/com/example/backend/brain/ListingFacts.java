package com.example.backend.brain;

import com.example.backend.entity.enums.AnnonceFeature;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.PropertyCategory;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ce que l'agence déclare d'un bien, dans les mots que le brain attend : « appartement » et non
 * {@code APARTMENT}, « à louer » et non {@code RENT}. Une valeur absente n'est pas envoyée.
 */
public record ListingFacts(
        String title,
        String description,
        String category,
        AnnonceType type,
        String city,
        String district,
        Double surface,
        BigDecimal price,
        String currency,
        Integer rooms,
        Integer bedrooms,
        Integer bathrooms,
        Integer floor,
        Integer totalFloors,
        Integer yearBuilt,
        Double landSurface,
        Boolean furnished,
        String condition,
        List<String> features) {

    public static ListingFacts of(com.example.backend.entity.Annonce a) {
        return new ListingFacts(
                a.getTitle(),
                a.getDescription(),
                a.getCategory(),
                a.getType(),
                a.getCity(),
                a.getDistrict(),
                a.getSurface(),
                a.getPrice(),
                a.getCurrency(),
                a.getRooms(),
                a.getBedrooms(),
                a.getBathrooms(),
                a.getFloor(),
                a.getTotalFloors(),
                a.getYearBuilt(),
                a.getLandSurface(),
                a.getFurnished(),
                a.getPropertyCondition(),
                a.getFeatures());
    }

    /** Corps {@code declared} du module vision du brain. */
    public Map<String, Object> declared() {
        Map<String, Object> d = new HashMap<>();
        put(d, "title", title);
        put(d, "description", description);
        put(d, "category", categoryLabel(category));
        put(d, "type", typeLabel(type));
        put(d, "city", city);
        put(d, "district", district);
        put(d, "surface", surface);
        put(d, "price", price != null ? price.doubleValue() : null);
        put(d, "currency", currency);
        put(d, "rooms", rooms);
        put(d, "bedrooms", bedrooms);
        put(d, "bathrooms", bathrooms);
        put(d, "floor", floor);
        put(d, "total_floors", totalFloors);
        put(d, "year_built", yearBuilt);
        put(d, "land_surface", landSurface);
        put(d, "furnished", furnished);
        put(d, "condition", condition);
        List<String> labels = AnnonceFeature.brainLabels(features);
        if (!labels.isEmpty()) {
            d.put("features", labels);
        }
        return d;
    }

    /** « appartement » pour {@code APARTMENT} ; une valeur inconnue reste telle quelle. */
    public static String categoryLabel(String category) {
        return PropertyCategory.from(category).map(PropertyCategory::getLabel).orElse(category);
    }

    static String typeLabel(AnnonceType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case SALE -> "à vendre";
            case RENT, RENTAL, LEASE -> "à louer";
            case SEASONAL -> "à louer pour les vacances";
            case EXCHANGE -> "à échanger";
        };
    }

    private static void put(Map<String, Object> map, String key, Object value) {
        if (value != null && !(value instanceof String s && s.isBlank())) {
            map.put(key, value);
        }
    }
}
