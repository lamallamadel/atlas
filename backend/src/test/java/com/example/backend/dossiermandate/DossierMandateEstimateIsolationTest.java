package com.example.backend.dossiermandate;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * L'estimation de l'agence ne sort pas du paquet (SF-03 R-CRM-21) : ni l'espace du propriétaire, ni
 * la liste des dossiers, ni les exports, ni l'API publique, ni les webhooks, ni l'assistant ne
 * peuvent la lire, puisqu'aucun autre code ne connaît ni les classes ni la table.
 *
 * <p>La montrer au propriétaire demande donc de toucher ce test : c'est une décision, pas un import
 * de plus.
 */
class DossierMandateEstimateIsolationTest {

    private static final Path MAIN = Path.of("src/main");
    private static final Path PACKAGE = Path.of("src/main/java/com/example/backend/dossiermandate");

    /**
     * Les seuls fichiers qui nomment ce paquet ou sa table : le garde du périmètre (un agent
     * restreint ne charge pas la ligne d'un collègue) et la migration qui crée la table.
     */
    private static final Set<Path> ALLOWED =
            Set.of(
                    Path.of("src/main/java/com/example/backend/security/DossierScopeGuard.java"),
                    Path.of("src/main/resources/db/migration/V271__Dossier_mandate_estimate.sql"));

    private static final Pattern REFERENCE =
            Pattern.compile("backend\\.dossiermandate|dossier_mandate_estimate");

    @Test
    void nothingOutsideThePackage_knowsTheEstimateOfAMandate() throws IOException {
        List<String> leaks = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                if (file.startsWith(PACKAGE) || ALLOWED.contains(file) || !text(file)) {
                    continue;
                }
                if (REFERENCE.matcher(Files.readString(file, StandardCharsets.UTF_8)).find()) {
                    leaks.add(file.toString());
                }
            }
        }

        assertThat(leaks)
                .as("fichiers qui référencent l'estimation du mandat hors de son paquet")
                .isEmpty();
    }

    private static boolean text(Path file) {
        String name = file.getFileName().toString();
        return name.endsWith(".java")
                || name.endsWith(".sql")
                || name.endsWith(".xml")
                || name.endsWith(".yml")
                || name.endsWith(".yaml")
                || name.endsWith(".properties")
                || name.endsWith(".json");
    }
}
