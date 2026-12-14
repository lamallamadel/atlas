package com.example.backend.service;

import com.example.backend.entity.Annonce;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Rattrapage de {@code annonce.features_index} (V194) pour les annonces dont les équipements ont
 * été enregistrés avant la colonne : sans lui, elles n'apparaîtraient pas dans la recherche du
 * portail par équipement. Les annonces enregistrées ensuite le reçoivent par {@code
 * Annonce.setFeatures}. Une seule passe au démarrage, sans effet quand tout est à jour.
 */
@Component
public class AnnonceFeaturesIndex implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AnnonceFeaturesIndex.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final DataSource dataSource;

    public AnnonceFeaturesIndex(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        try (Connection c = dataSource.getConnection()) {
            int n = fill(c);
            if (n > 0) {
                log.info("Index des équipements rattrapé pour {} annonce(s).", n);
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("Index des équipements des annonces non rattrapé : {}", e.getMessage());
        }
    }

    public static int fill(Connection c) throws SQLException {
        Map<Long, String> index = new LinkedHashMap<>();
        try (PreparedStatement ps =
                        c.prepareStatement(
                                "SELECT id, features_json FROM annonce"
                                        + " WHERE features_index IS NULL AND features_json IS NOT NULL");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String value = Annonce.featuresIndexOf(codes(rs.getString(2)));
                if (value != null) {
                    index.put(rs.getLong(1), value);
                }
            }
        }
        int n = 0;
        try (PreparedStatement ps =
                c.prepareStatement(
                        "UPDATE annonce SET features_index = ? WHERE id = ? AND features_index IS NULL")) {
            for (Map.Entry<Long, String> e : index.entrySet()) {
                ps.setString(1, e.getValue());
                ps.setLong(2, e.getKey());
                n += ps.executeUpdate();
            }
        }
        return n;
    }

    /** Codes d'un {@code features_json} ; tolère un JSON stocké comme texte (H2). */
    static List<String> codes(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return out;
        }
        try {
            JsonNode node = JSON.readTree(raw);
            if (node.isTextual()) {
                node = JSON.readTree(node.asText());
            }
            for (JsonNode n : node) {
                if (n.isTextual() && !n.asText().isBlank()) {
                    out.add(n.asText());
                }
            }
        } catch (Exception e) {
            return List.of();
        }
        return out;
    }
}
