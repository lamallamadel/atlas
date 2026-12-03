package com.example.backend.branding;

import com.example.backend.entity.OrganizationEntity;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Clé publique des organisations créées avant la page agence ou insérées en SQL (données de
 * démonstration) : tirée une fois au démarrage. Les nouvelles la reçoivent à la création ({@link
 * OrganizationEntity}). Idempotent : seules les lignes sans clé sont touchées.
 */
@Component
public class AgencyPublicKeys implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AgencyPublicKeys.class);

    private final DataSource dataSource;

    public AgencyPublicKeys(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        try (Connection c = dataSource.getConnection()) {
            int n = fill(c);
            if (n > 0) {
                log.info("Clé publique attribuée à {} organisation(s).", n);
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("Clés publiques des agences non attribuées : {}", e.getMessage());
        }
    }

    /**
     * Attribue une clé aux organisations qui n'en ont pas, sur la connexion (et transaction)
     * donnée.
     */
    public static int fill(Connection c) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement ps =
                        c.prepareStatement("SELECT id FROM organization WHERE public_key IS NULL");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ids.add(rs.getLong(1));
            }
        }
        int n = 0;
        try (PreparedStatement ps =
                c.prepareStatement(
                        "UPDATE organization SET public_key = ? WHERE id = ? AND public_key IS NULL")) {
            for (Long id : ids) {
                ps.setString(1, OrganizationEntity.newPublicKey());
                ps.setLong(2, id);
                n += ps.executeUpdate();
            }
        }
        return n;
    }
}
