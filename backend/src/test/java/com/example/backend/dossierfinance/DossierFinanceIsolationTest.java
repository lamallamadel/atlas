package com.example.backend.dossierfinance;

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
 * Rien ne sort du paquet (SF-03 R-CRM-19) : ni la liste des dossiers, ni les exports, ni l'API
 * publique, ni les webhooks, ni MCP, ni l'assistant, ni l'espace client ne peuvent lire le
 * financement ou la solvabilité, puisqu'aucun autre code ne connaît ni les classes ni la table.
 *
 * <p>Ouvrir un de ces accès demande donc de toucher ce test : la décision se prend à la relecture,
 * avec le juriste (loi 09-08), pas par un import de plus.
 */
class DossierFinanceIsolationTest {

    private static final Path MAIN = Path.of("src/main");
    private static final Path PACKAGE = Path.of("src/main/java/com/example/backend/dossierfinance");

    /**
     * Les seuls fichiers qui nomment ce paquet ou sa table : le garde du périmètre (un agent
     * restreint ne charge pas la ligne d'un collègue) et la migration qui crée la table.
     */
    private static final Set<Path> ALLOWED =
            Set.of(
                    Path.of("src/main/java/com/example/backend/security/DossierScopeGuard.java"),
                    Path.of("src/main/resources/db/migration/V270__Dossier_finance.sql"));

    /**
     * Le paquet (toute classe s'importe par lui) ou la table. Le nom du module, {@code
     * module.dossier_finance}, n'est pas une lecture : il sert à l'allumer et à l'éteindre.
     */
    private static final Pattern REFERENCE =
            Pattern.compile("backend\\.dossierfinance|(?<!module\\.)dossier_finance\\b");

    @Test
    void nothingOutsideThePackage_knowsTheFinanceOfADossier() throws IOException {
        List<String> leaks = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                if (file.startsWith(PACKAGE) || ALLOWED.contains(file) || !text(file)) {
                    continue;
                }
                String content = Files.readString(file, StandardCharsets.UTF_8);
                if (REFERENCE.matcher(content).find()) {
                    leaks.add(file.toString());
                }
            }
        }

        assertThat(leaks)
                .as("fichiers qui référencent le financement hors de son paquet")
                .isEmpty();
    }

    /** Les montants ne passent par aucune autre entité : les colonnes n'existent que dans V270. */
    @Test
    void amountColumns_existOnlyInTheFinanceTable() throws IOException {
        Pattern columns = Pattern.compile("down_payment|loan_amount|monthly_net_income");
        List<String> others = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/db/migration"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                if (ALLOWED.contains(file)) {
                    continue;
                }
                if (columns.matcher(Files.readString(file, StandardCharsets.UTF_8)).find()) {
                    others.add(file.toString());
                }
            }
        }

        assertThat(others).as("migrations qui portent un montant du financement").isEmpty();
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
