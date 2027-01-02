package com.example.backend.invariants;

import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Règles de cohérence des données : chaque requête renvoie les lignes qui les violent, et doit donc
 * renvoyer zéro ligne. Exécutées après chaque test E2E backend ({@code BaseBackendE2ETest}) ; un
 * bug de données corrigé ajoute sa règle ici, avec un test qui prouve qu'elle le détecte ({@code
 * DataInvariantsBackendE2ETest}).
 */
public final class DataInvariants {

    /** Une règle : un nom lisible et la requête qui renvoie les identifiants fautifs. */
    public record Rule(String name, String description, String sql) {}

    public record Violation(String rule, String description, List<String> rows) {
        @Override
        public String toString() {
            return rule + " — " + description + " : " + rows;
        }
    }

    public static final List<Rule> RULES =
            List.of(
                    new Rule(
                            "estimation-de-demande-sans-demande",
                            "une estimation faite sur une demande de mandat pointe une demande"
                                    + " qui existe, ou plus aucune quand la demande a disparu"
                                    + " (SF-33, EX-AGT-095)",
                            "SELECT v.id FROM valuation v WHERE v.mandate_request_id IS NOT NULL"
                                    + " AND NOT EXISTS (SELECT 1 FROM mandate_request r WHERE"
                                    + " r.id = v.mandate_request_id)"),
                    new Rule(
                            "annonce-bloquee-hors-ligne",
                            "une annonce suspendue par l'équipe Atlas n'est pas en ligne (SF-26)",
                            "SELECT id FROM annonce WHERE platform_held_at IS NOT NULL AND status ="
                                    + " 'PUBLISHED'"),
                    new Rule(
                            "historique-meme-agence",
                            "une ligne d'historique de statut porte l'org_id de son dossier",
                            "SELECT h.id FROM dossier_status_history h JOIN dossier d ON d.id ="
                                    + " h.dossier_id WHERE h.org_id <> d.org_id"),
                    new Rule(
                            "historique-dernier-statut",
                            "le dernier changement enregistré mène au statut actuel du dossier",
                            "SELECT d.id FROM dossier d JOIN dossier_status_history h ON"
                                    + " h.dossier_id = d.id WHERE h.id = (SELECT MAX(h2.id) FROM"
                                    + " dossier_status_history h2 WHERE h2.dossier_id = d.id AND"
                                    + " h2.to_code IS NOT NULL) AND d.status_code IS NOT NULL AND"
                                    + " h.to_code <> d.status_code"),
                    new Rule(
                            "issue-dossier-clos",
                            "une issue enregistrée (gagné/perdu) correspond à un dossier clos de"
                                    + " la même issue et de la même agence",
                            "SELECT o.dossier_id FROM dossier_outcome o JOIN dossier d ON d.id ="
                                    + " o.dossier_id WHERE d.status NOT IN ('WON', 'LOST') OR"
                                    + " o.outcome <> d.status OR o.org_id <> d.org_id"),
                    new Rule(
                            "condition-suspensive-meme-agence",
                            "une condition suspensive et sa tâche appartiennent à l'agence du"
                                    + " dossier",
                            "SELECT c.id FROM closing_condition c JOIN dossier d ON d.id ="
                                    + " c.dossier_id LEFT JOIN task t ON t.id = c.task_id WHERE"
                                    + " c.org_id <> d.org_id OR (c.task_id IS NOT NULL AND (t.id"
                                    + " IS NULL OR t.org_id <> c.org_id))"),
                    new Rule(
                            "role-avec-personne",
                            "un rôle, même clos, pointe une fiche contact dès que le dossier a son"
                                    + " affaire",
                            "SELECT p.id FROM partie_prenante p JOIN dossier d ON d.id ="
                                    + " p.dossier_id WHERE p.contact_id IS NULL AND"
                                    + " d.opportunity_id IS NOT NULL"),
                    new Rule(
                            "rendez-vous-meme-agence",
                            "un rendez-vous appartient à l'agence de son dossier",
                            "SELECT a.id FROM appointment a JOIN dossier d ON d.id = a.dossier_id"
                                    + " WHERE a.org_id <> d.org_id"),
                    new Rule(
                            "tache-meme-agence",
                            "une tâche liée à un dossier appartient à l'agence de ce dossier",
                            "SELECT t.id FROM task t JOIN dossier d ON d.id = t.dossier_id WHERE"
                                    + " t.org_id <> d.org_id"),
                    new Rule(
                            "reservation-creneau",
                            "une réservation active bloque son créneau et garde un rendez-vous"
                                    + " actif de son agence ; annulée, elle libère le créneau",
                            "SELECT b.id FROM visit_booking b LEFT JOIN appointment a ON a.id ="
                                    + " b.appointment_id WHERE (b.status = 'CANCELLED' AND"
                                    + " b.slot_key IS NOT NULL) OR (b.status <> 'CANCELLED' AND"
                                    + " (b.slot_key IS NULL OR a.id IS NULL OR a.org_id <>"
                                    + " b.org_id OR a.status = 'CANCELLED'))"),
                    new Rule(
                            "facture-montants",
                            "le TTC d'une facture est la somme du HT et de la TVA",
                            "SELECT i.number FROM agency_invoice i WHERE i.amount_ttc_cents <>"
                                    + " i.amount_ht_cents + i.tva_cents"),
                    new Rule(
                            "dossier-avec-personne",
                            "un dossier a un lead ; un mandat n'en a pas (ADR 0015)",
                            "SELECT id FROM dossier WHERE (lead_id IS NULL) <>"
                                    + " (COALESCE(case_type, '') IN ('CRM_MANDATE_SALE',"
                                    + " 'CRM_MANDATE_RENT'))"),
                    new Rule(
                            "espace-client-meme-agence",
                            "liens, messages, demandes et avis de l'espace client sont dans"
                                    + " l'agence du dossier",
                            "SELECT 'lien ' || t.id FROM client_auth_token t JOIN dossier d ON d.id"
                                    + " = t.dossier_id WHERE d.org_id <> t.org_id UNION ALL SELECT"
                                    + " 'message ' || m.id FROM client_secure_message m JOIN dossier d"
                                    + " ON d.id = m.dossier_id WHERE d.org_id <> m.org_id UNION ALL"
                                    + " SELECT 'demande ' || r.id FROM client_appointment_request r"
                                    + " JOIN dossier d ON d.id = r.dossier_id WHERE d.org_id <>"
                                    + " r.org_id UNION ALL SELECT 'avis ' || s.id FROM"
                                    + " client_satisfaction_survey s JOIN dossier d ON d.id ="
                                    + " s.dossier_id WHERE d.org_id <> s.org_id"),
                    new Rule(
                            "espace-client-demande-acceptee",
                            "une demande de rendez-vous acceptée pointe un rendez-vous du dossier",
                            "SELECT r.id FROM client_appointment_request r LEFT JOIN appointment a"
                                    + " ON a.id = r.appointment_id WHERE r.status = 'ACCEPTED' AND"
                                    + " (a.id IS NULL OR a.dossier_id <> r.dossier_id)"),
                    new Rule(
                            "integration-deconnectee-sans-jeton",
                            "une intégration déconnectée ne garde aucun jeton (SF-15, EX-INT-009)",
                            "SELECT id FROM integration_connection WHERE status = 'DECONNECTEE'"
                                    + " AND (access_token_encrypted IS NOT NULL OR"
                                    + " refresh_token_encrypted IS NOT NULL)"),
                    new Rule(
                            "integration-portee-membre",
                            "une connexion personnelle a un membre, une connexion d'agence n'en a"
                                    + " pas (SF-15, R-INT-01 et R-INT-02)",
                            "SELECT id FROM integration_connection WHERE (scope_level = 'USER'"
                                    + " AND user_id IS NULL) OR (scope_level = 'ORG' AND user_id IS"
                                    + " NOT NULL)"),
                    new Rule(
                            "facture-totaux-des-lignes",
                            "les totaux d'une demande de facture sont la somme de ses lignes, et"
                                    + " TTC = HT + TVA (SF-25, EX-CPT-007)",
                            "SELECT r.id FROM fee_invoice_request r LEFT JOIN (SELECT request_id,"
                                    + " SUM(total_ht_cents) ht, SUM(total_tva_cents) tva,"
                                    + " SUM(total_ttc_cents) ttc FROM fee_invoice_line GROUP BY"
                                    + " request_id) l ON l.request_id = r.id WHERE"
                                    + " r.total_ttc_cents <> r.total_ht_cents + r.total_tva_cents"
                                    + " OR r.total_ht_cents <> COALESCE(l.ht, 0)"
                                    + " OR r.total_tva_cents <> COALESCE(l.tva, 0)"
                                    + " OR r.total_ttc_cents <> COALESCE(l.ttc, 0)"),
                    new Rule(
                            "facture-emise-numerotee",
                            "un document émis porte le numéro légal rendu par le logiciel"
                                    + " comptable, et seul un document émis en porte un (SF-25,"
                                    + " R-CPT-02)",
                            "SELECT id FROM fee_invoice_request WHERE (status IN ('ISSUED',"
                                    + " 'PARTIALLY_PAID', 'PAID', 'CREDITED') AND (legal_number IS"
                                    + " NULL OR issued_at IS NULL)) OR (status NOT IN ('ISSUED',"
                                    + " 'PARTIALLY_PAID', 'PAID', 'CREDITED') AND legal_number IS"
                                    + " NOT NULL)"),
                    new Rule(
                            "facture-regle-au-plus-ttc",
                            "le réglé d'une facture égale ses règlements comptés et ne dépasse pas"
                                    + " son TTC (SF-25, EX-CPT-011)",
                            "SELECT r.id FROM fee_invoice_request r LEFT JOIN (SELECT request_id,"
                                    + " SUM(amount_cents) paid FROM fee_payment WHERE status ="
                                    + " 'RECORDED' GROUP BY request_id) p ON p.request_id = r.id"
                                    + " WHERE r.paid_cents <> COALESCE(p.paid, 0) OR r.paid_cents >"
                                    + " r.total_ttc_cents"),
                    new Rule(
                            "oauth-accord-application-supprimee",
                            "une application supprimée n'a plus d'accord actif, et un accord est"
                                    + " de la même agence que son application (SF-28, EX-OAU-004)",
                            "SELECT g.id FROM oauth_grant g JOIN oauth_app a ON a.id = g.app_id"
                                    + " WHERE (a.status = 'DELETED' AND g.revoked_at IS NULL)"
                                    + " OR g.org_id <> a.org_id"),
                    new Rule(
                            "reunion-terminee-datee",
                            "une réunion terminée porte son heure de fin, une autre n'en a pas"
                                    + " (SF-32)",
                            "SELECT id FROM meeting WHERE (status = 'ENDED' AND ended_at IS NULL)"
                                    + " OR (status <> 'ENDED' AND ended_at IS NOT NULL)"),
                    new Rule(
                            "reunion-hote-participant",
                            "l'hôte d'une réunion en est toujours participant (SF-32, R-MTG-01)",
                            "SELECT m.id FROM meeting m WHERE NOT EXISTS (SELECT 1 FROM"
                                    + " meeting_participant p WHERE p.meeting_id = m.id AND"
                                    + " p.user_id = m.host_id)"),
                    new Rule(
                            "reunion-action-tache",
                            "une action liée à une tâche est marquée envoyée, et la tâche est de la"
                                    + " même agence (SF-32, EX-MTG-043)",
                            "SELECT a.id FROM meeting_action a JOIN task t ON t.id = a.task_id WHERE"
                                    + " a.sent_at IS NULL OR a.org_id <> t.org_id"),
                    new Rule(
                            "pieces-agence-liste-coherente",
                            "la liste des pièces d'une agence ne vise qu'un type qui en attend, sans"
                                    + " nom vide ni deux pièces au même rang (SF-03, EX-CRM-063)",
                            "SELECT r.id FROM dossier_piece_rule r WHERE r.case_type NOT IN"
                                    + " ('CRM_LEAD_BUY', 'CRM_LEAD_RENT', 'CRM_MANDATE_SALE',"
                                    + " 'CRM_MANDATE_RENT') OR TRIM(r.label) = '' OR EXISTS (SELECT 1"
                                    + " FROM dossier_piece_rule o WHERE o.org_id = r.org_id AND"
                                    + " o.case_type = r.case_type AND o.display_order ="
                                    + " r.display_order AND o.id <> r.id)"),
                    new Rule(
                            "piece-vue-sur-place-signee",
                            "une mention « vue sur place » porte le nom de qui l'a posée et"
                                    + " appartient à l'agence de son dossier (SF-03, R-CRM-15)",
                            "SELECT s.id FROM dossier_piece_seen s JOIN dossier d ON d.id ="
                                    + " s.dossier_id WHERE s.org_id <> d.org_id OR s.seen_by_name IS"
                                    + " NULL OR TRIM(s.seen_by_name) = ''"),
                    new Rule(
                            "financement-solvabilite-coherent",
                            "une ligne de financement appartient à l'agence de son dossier, ne"
                                    + " porte aucun montant négatif, n'est pas vide et ne mêle pas"
                                    + " financement et solvabilité (SF-03, EX-CRM-064)",
                            "SELECT f.id FROM dossier_finance f JOIN dossier d ON d.id ="
                                    + " f.dossier_id WHERE f.org_id <> d.org_id OR f.down_payment <"
                                    + " 0 OR f.loan_amount < 0 OR f.monthly_net_income < 0 OR"
                                    + " ((f.down_payment IS NOT NULL OR f.loan_amount IS NOT NULL"
                                    + " OR f.bank_agreement IS NOT NULL) AND (f.employment_status"
                                    + " IS NOT NULL OR f.occupation IS NOT NULL OR"
                                    + " f.monthly_net_income IS NOT NULL)) OR (f.down_payment IS"
                                    + " NULL AND f.loan_amount IS NULL AND f.bank_agreement IS"
                                    + " NULL AND f.employment_status IS NULL AND f.occupation IS"
                                    + " NULL AND f.monthly_net_income IS NULL)"),
                    new Rule(
                            "estimation-de-mandat-coherente",
                            "une estimation de l'agence appartient à l'agence de son dossier,"
                                    + " porte une fourchette positive et ordonnée, et ne vit que sur"
                                    + " un mandat de vente (SF-03, EX-CRM-070)",
                            "SELECT e.id FROM dossier_mandate_estimate e JOIN dossier d ON d.id ="
                                    + " e.dossier_id WHERE e.org_id <> d.org_id OR e.estimate_low <="
                                    + " 0 OR e.estimate_low > e.estimate_high OR d.case_type IS NULL"
                                    + " OR d.case_type <> 'CRM_MANDATE_SALE'"),
                    new Rule(
                            "honoraires-de-mandat-coherents",
                            "des honoraires saisis appartiennent à l'agence de leur dossier et ne"
                                    + " vivent que sur un mandat de vente (SF-03, EX-CRM-086)",
                            "SELECT f.id FROM dossier_mandate_fee f JOIN dossier d ON d.id ="
                                    + " f.dossier_id WHERE f.org_id <> d.org_id OR d.case_type IS"
                                    + " NULL OR d.case_type <> 'CRM_MANDATE_SALE'"),
                    new Rule(
                            "candidat-retenu-coherent",
                            "un candidat retenu relie un mandat de location au dossier d'un"
                                    + " locataire de la même agence (SF-03, EX-CRM-087)",
                            "SELECT r.id FROM dossier_retained_candidate r JOIN dossier m ON m.id"
                                    + " = r.dossier_id JOIN dossier c ON c.id ="
                                    + " r.candidate_dossier_id WHERE r.org_id <> m.org_id OR"
                                    + " r.org_id <> c.org_id OR m.case_type IS NULL OR m.case_type"
                                    + " <> 'CRM_MANDATE_RENT' OR c.case_type IS NULL OR c.case_type"
                                    + " <> 'CRM_LEAD_RENT'"),
                    new Rule(
                            "plan-de-suivi-ouvert-unique",
                            "un dossier a au plus un plan de suivi ouvert (proposé, actif ou en"
                                    + " pause), qui porte sa clé d'unicité ; un plan fermé ne la"
                                    + " porte plus (SF-33, EX-AGT-061)",
                            "SELECT p.id FROM follow_up_plan p WHERE (p.status IN ('PROPOSED',"
                                    + " 'ACTIVE', 'PAUSED') AND (p.open_key IS NULL OR EXISTS"
                                    + " (SELECT 1 FROM follow_up_plan o WHERE o.dossier_id ="
                                    + " p.dossier_id AND o.id <> p.id AND o.status IN ('PROPOSED',"
                                    + " 'ACTIVE', 'PAUSED')))) OR (p.status NOT IN ('PROPOSED',"
                                    + " 'ACTIVE', 'PAUSED') AND p.open_key IS NOT NULL)"),
                    new Rule(
                            "plan-de-suivi-non-valide-sans-envoi",
                            "une étape d'un plan de suivi proposé ou écarté n'a ni message"
                                    + " sortant, ni échéance, ni autre état que « prévue » : rien"
                                    + " ne part avant la validation du plan entier (SF-33,"
                                    + " R-AGT-11)",
                            "SELECT s.id FROM follow_up_step s JOIN follow_up_plan p ON p.id ="
                                    + " s.plan_id WHERE p.status IN ('PROPOSED', 'DISMISSED') AND"
                                    + " (s.outbound_message_id IS NOT NULL OR s.due_at IS NOT NULL"
                                    + " OR s.status <> 'PLANNED')"));

    private final JdbcTemplate jdbc;

    public DataInvariants(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Toutes les règles violées, avec au plus 20 lignes fautives chacune. */
    public List<Violation> check() {
        List<Violation> violations = new ArrayList<>();
        for (Rule rule : RULES) {
            List<String> rows =
                    jdbc.queryForList(rule.sql()).stream().map(DataInvariants::first).toList();
            if (!rows.isEmpty()) {
                violations.add(new Violation(rule.name(), rule.description(), cap(rows)));
            }
        }
        statusCodes().ifPresent(violations::add);
        return violations;
    }

    /**
     * Règle calculée en Java (elle dépend du catalogue) : pour un dossier suivi par un workflow
     * système, le code de statut est un état de ce workflow et le statut affiché ({@code status})
     * en est la projection.
     */
    private Optional<Violation> statusCodes() {
        List<String> bad = new ArrayList<>();
        List<Map<String, Object>> rows =
                jdbc.queryForList(
                        "SELECT d.id, d.org_id, d.case_type, d.status, d.status_code FROM dossier d"
                                + " WHERE d.status_code IS NOT NULL AND NOT EXISTS (SELECT 1 FROM"
                                + " workflow_definition w WHERE w.org_id = d.org_id AND"
                                + " w.case_type = COALESCE(d.case_type, 'CRM_LEAD') AND"
                                + " w.is_active = TRUE AND w.is_published = TRUE)");
        for (Map<String, Object> row : rows) {
            String caseType = DossierStatusCodes.effectiveCaseType(str(row, "case_type"));
            Optional<DossierWorkflow> workflow = DossierWorkflowCatalog.systemWorkflow(caseType);
            if (workflow.isEmpty()) {
                continue;
            }
            String code = str(row, "status_code");
            String status = str(row, "status");
            Optional<DossierWorkflow.State> state = workflow.get().state(code);
            String id = String.valueOf(row.get("id"));
            if (state.isEmpty()) {
                bad.add(id + " (" + code + " hors du workflow " + caseType + ")");
                continue;
            }
            DossierStatus projected = DossierStatusCodes.project(code, state.get());
            if (status == null || !projected.name().equals(status)) {
                bad.add(id + " (" + code + " affiché " + status + ", attendu " + projected + ")");
            }
        }
        if (bad.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(
                new Violation(
                        "statut-du-workflow",
                        "le code de statut appartient au workflow du type de dossier et le statut"
                                + " affiché en est la projection",
                        cap(bad)));
    }

    private static String first(Map<String, Object> row) {
        return String.valueOf(row.values().iterator().next());
    }

    private static String str(Map<String, Object> row, String column) {
        Object v = row.get(column);
        return v == null ? null : v.toString();
    }

    private static List<String> cap(List<String> rows) {
        return rows.size() <= 20 ? rows : rows.subList(0, 20);
    }
}
