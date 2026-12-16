package com.example.backend.dto;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceFeature;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.neuf.VirtualTours;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class AnnonceMapper {

    public Annonce toEntity(AnnonceCreateRequest request) {
        Annonce annonce = new Annonce();
        annonce.setTitle(request.getTitle());
        annonce.setDescription(request.getDescription());
        annonce.setCategory(request.getCategory());
        annonce.setType(request.getType());
        annonce.setAddress(request.getAddress());
        annonce.setSurface(request.getSurface());
        annonce.setCity(request.getCity());
        annonce.setPrice(request.getPrice());
        annonce.setCurrency(request.getCurrency());
        annonce.setPhotos(request.getPhotos());
        annonce.setRulesJson(AnnonceConditions.validate(request.getRulesJson()));
        annonce.setMeta(request.getMeta());
        annonce.setRooms(request.getRooms());
        annonce.setBedrooms(request.getBedrooms());
        annonce.setBathrooms(request.getBathrooms());
        annonce.setFloor(request.getFloor());
        annonce.setTotalFloors(request.getTotalFloors());
        annonce.setYearBuilt(request.getYearBuilt());
        annonce.setFurnished(request.getFurnished());
        annonce.setVideoUrl(VirtualTours.checkVideo(request.getVideoUrl()));
        annonce.setVirtualTourUrl(VirtualTours.check(request.getVirtualTourUrl()));
        annonce.setPropertyCondition(request.getPropertyCondition());
        annonce.setLandSurface(request.getLandSurface());
        annonce.setFeatures(cleanFeatures(request.getFeatures()));
        checkCondition(annonce.getPropertyCondition());
        annonce.setDistrict(request.getDistrict());
        applyLocation(
                annonce,
                request.getLatitude(),
                request.getLongitude(),
                request.getLocationPrecision(),
                false);
        annonce.setStatus(request.getStatus() != null ? request.getStatus() : AnnonceStatus.DRAFT);
        return annonce;
    }

    public void updateEntity(Annonce annonce, AnnonceUpdateRequest request) {
        if (request.getTitle() != null) {
            annonce.setTitle(request.getTitle());
        }
        if (request.getDescription() != null) {
            annonce.setDescription(request.getDescription());
        }
        if (request.getCategory() != null) {
            annonce.setCategory(request.getCategory());
        }
        if (request.getType() != null) {
            annonce.setType(request.getType());
        }
        if (request.getAddress() != null) {
            annonce.setAddress(request.getAddress());
        }
        if (request.getSurface() != null) {
            annonce.setSurface(request.getSurface());
        }
        if (request.getCity() != null) {
            annonce.setCity(request.getCity());
        }
        if (request.getPrice() != null) {
            annonce.setPrice(request.getPrice());
        }
        if (request.getCurrency() != null) {
            annonce.setCurrency(request.getCurrency());
        }
        if (request.getPhotos() != null) {
            annonce.setPhotos(request.getPhotos());
        }
        if (request.getRulesJson() != null) {
            annonce.setRulesJson(AnnonceConditions.validate(request.getRulesJson()));
        }
        if (request.getMeta() != null) {
            annonce.setMeta(request.getMeta());
        }
        if (request.getRooms() != null) {
            annonce.setRooms(request.getRooms());
        }
        if (request.getBedrooms() != null) {
            annonce.setBedrooms(request.getBedrooms());
        }
        if (request.getBathrooms() != null) {
            annonce.setBathrooms(request.getBathrooms());
        }
        if (request.getFloor() != null) {
            annonce.setFloor(request.getFloor());
        }
        if (request.getTotalFloors() != null) {
            annonce.setTotalFloors(request.getTotalFloors());
        }
        if (request.getYearBuilt() != null) {
            annonce.setYearBuilt(request.getYearBuilt());
        }
        if (request.getFurnished() != null) {
            annonce.setFurnished(request.getFurnished());
        }
        // Vide = effacer, absent = inchangé.
        if (request.getVideoUrl() != null) {
            annonce.setVideoUrl(VirtualTours.checkVideo(request.getVideoUrl()));
        }
        if (request.getVirtualTourUrl() != null) {
            annonce.setVirtualTourUrl(VirtualTours.check(request.getVirtualTourUrl()));
        }
        if (request.getPropertyCondition() != null) {
            annonce.setPropertyCondition(request.getPropertyCondition());
        }
        if (request.getLandSurface() != null) {
            annonce.setLandSurface(request.getLandSurface());
        }
        if (request.getFeatures() != null) {
            annonce.setFeatures(cleanFeatures(request.getFeatures()));
        }
        clearFields(annonce, request.getClearFields());
        checkCondition(annonce.getPropertyCondition());
        if (request.getDistrict() != null) {
            annonce.setDistrict(request.getDistrict().isBlank() ? null : request.getDistrict());
        }
        applyLocation(
                annonce,
                request.getLatitude(),
                request.getLongitude(),
                request.getLocationPrecision(),
                Boolean.TRUE.equals(request.getClearLocation()));
        if (request.getStatus() != null) {
            annonce.setStatus(request.getStatus());
        }
    }

    public AnnonceResponse toResponse(Annonce annonce) {
        AnnonceResponse response = new AnnonceResponse();
        response.setId(annonce.getId());
        response.setOrgId(annonce.getOrgId());
        response.setTitle(annonce.getTitle());
        response.setDescription(annonce.getDescription());
        response.setCategory(annonce.getCategory());
        response.setType(annonce.getType());
        response.setAddress(annonce.getAddress());
        response.setSurface(annonce.getSurface());
        response.setCity(annonce.getCity());
        response.setPrice(annonce.getPrice());
        response.setCurrency(annonce.getCurrency());
        response.setStatus(annonce.getStatus());
        response.setPhotos(annonce.getPhotos());
        response.setRulesJson(annonce.getRulesJson());
        response.setMeta(annonce.getMeta());
        response.setRooms(annonce.getRooms());
        response.setBedrooms(annonce.getBedrooms());
        response.setBathrooms(annonce.getBathrooms());
        response.setFloor(annonce.getFloor());
        response.setTotalFloors(annonce.getTotalFloors());
        response.setYearBuilt(annonce.getYearBuilt());
        response.setFurnished(annonce.getFurnished());
        response.setVideoUrl(annonce.getVideoUrl());
        response.setVirtualTourUrl(annonce.getVirtualTourUrl());
        response.setPropertyCondition(annonce.getPropertyCondition());
        response.setLandSurface(annonce.getLandSurface());
        response.setFeatures(annonce.getFeatures());
        response.setLatitude(annonce.getLatitude());
        response.setLongitude(annonce.getLongitude());
        response.setLocationPrecision(annonce.getLocationPrecision());
        response.setDistrict(annonce.getDistrict());
        response.setAiScore(annonce.getAiScore());
        response.setAiScoreDetails(annonce.getAiScoreDetails());
        response.setFraudScore(annonce.getFraudScore());
        response.setFraudStatut(annonce.getFraudStatut());
        // Calculé ici : la colonne n'est à jour qu'après l'écriture en base.
        response.setToCheck(
                annonce.getStatus() != AnnonceStatus.ARCHIVED
                        && com.example.backend.entity.TrustSignals.unreviewed(annonce));
        response.setFraudAlertes(annonce.getFraudAlertes());
        response.setDuplicateOfId(annonce.getDuplicateOfId());
        response.setDuplicateSimilarity(annonce.getDuplicateSimilarity());
        response.setDuplicateStatut(annonce.getDuplicateStatut());
        response.setCreatedAt(annonce.getCreatedAt());
        response.setUpdatedAt(annonce.getUpdatedAt());
        response.setCreatedBy(annonce.getCreatedBy());
        response.setUpdatedBy(annonce.getUpdatedBy());
        return response;
    }

    /** Codes connus uniquement, sans doublon ; un code inconnu est refusé (400). */
    static List<String> cleanFeatures(List<String> codes) {
        if (codes == null) {
            return null;
        }
        List<String> clean = new java.util.ArrayList<>();
        for (String c : codes) {
            String code = c == null ? "" : c.trim();
            if (!AnnonceFeature.isKnown(code)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "FEATURE_UNKNOWN: équipement inconnu « " + c + " »");
            }
            if (!clean.contains(code)) {
                clean.add(code);
            }
        }
        return clean;
    }

    /** Efface les caractéristiques nommées ; un nom inconnu est refusé (400). */
    static void clearFields(Annonce annonce, List<String> fields) {
        if (fields == null) {
            return;
        }
        for (String f : fields) {
            switch (f == null ? "" : f) {
                case "rooms" -> annonce.setRooms(null);
                case "bedrooms" -> annonce.setBedrooms(null);
                case "bathrooms" -> annonce.setBathrooms(null);
                case "floor" -> annonce.setFloor(null);
                case "totalFloors" -> annonce.setTotalFloors(null);
                case "yearBuilt" -> annonce.setYearBuilt(null);
                case "furnished" -> annonce.setFurnished(null);
                case "propertyCondition" -> annonce.setPropertyCondition(null);
                case "landSurface" -> annonce.setLandSurface(null);
                default ->
                        throw new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "CLEAR_FIELD_UNKNOWN: champ « " + f + " » non effaçable");
            }
        }
    }

    static void checkCondition(String condition) {
        if (condition != null && !AnnonceFeature.CONDITIONS.contains(condition)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "CONDITION_UNKNOWN: état inconnu « " + condition + " »");
        }
    }

    /**
     * Point de la carte : latitude et longitude vont ensemble (400 sinon). Sans précision indiquée,
     * un nouveau point est « approximatif » : le portail ne montre alors qu'une zone.
     */
    static void applyLocation(
            Annonce annonce, Double lat, Double lng, String precision, boolean clear) {
        if (clear) {
            annonce.setLatitude(null);
            annonce.setLongitude(null);
            annonce.setLocationPrecision(null);
            return;
        }
        if ((lat == null) != (lng == null)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "LOCATION_INCOMPLETE: la latitude et la longitude vont ensemble");
        }
        if (lat != null) {
            annonce.setLatitude(lat);
            annonce.setLongitude(lng);
            annonce.setLocationPrecision(
                    precision != null
                            ? precision
                            : annonce.getLocationPrecision() != null
                                    ? annonce.getLocationPrecision()
                                    : "APPROXIMATE");
        } else if (precision != null && annonce.getLatitude() != null) {
            annonce.setLocationPrecision(precision);
        }
    }
}
