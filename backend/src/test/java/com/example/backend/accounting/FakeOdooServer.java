package com.example.backend.accounting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Faux Odoo local pour les tests (SF-25) : {@code GET /web/version}, API JSON-2 ({@code POST
 * /json/2/<modèle>/<méthode>}, clé en {@code bearer}) et JSON-RPC ({@code /jsonrpc}, {@code
 * common.version}, {@code common.authenticate}, {@code object.execute_kw}). Il garde les clients,
 * factures, avoirs et paiements créés, calcule les totaux ligne par ligne et numérote à la
 * validation. Version, clé, pannes et refus se règlent par ses champs publics.
 */
public class FakeOdooServer implements AutoCloseable {

    public volatile String version = "19.0";
    public volatile String apiKey = "cle-odoo-test";
    public volatile String login = "atlas-tech";
    public volatile String database = "agence";
    /** Code renvoyé à tout appel (503, 403…) ; 0 : réponse normale. */
    public volatile int failWith = 0;

    public volatile String companyVat = "001234567000089";
    public volatile String lockDate = "2026-06-30";

    /** Une fois : la facture est créée, mais la réponse se perd (504). */
    public volatile boolean loseNextMoveReply = false;
    /** Totaux décalés d'un centime à la création d'une facture. */
    public volatile boolean totalsOffByOneCent = false;
    /** Attente avant de créer une facture, pour rendre visibles deux envois simultanés. */
    public volatile long slowMoveCreateMs = 0;
    /** Message d'erreur métier renvoyé à la validation d'une facture ; null : validée. */
    public volatile String postError = null;

    /** Chemin, en-tête de base et forme d'authentification de chaque appel, sans la clé. */
    public final List<String> calls = new CopyOnWriteArrayList<>();

    public final Map<Long, ObjectNode> partners = new ConcurrentHashMap<>();
    public final Map<Long, ObjectNode> moves = new ConcurrentHashMap<>();
    public final Map<Long, ObjectNode> payments = new ConcurrentHashMap<>();
    private final Map<Long, ObjectNode> wizards = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong(1000);
    private final AtomicInteger invoiceNumbers = new AtomicInteger();
    private final AtomicInteger refundNumbers = new AtomicInteger();

    private final ObjectMapper json = new ObjectMapper();
    private final HttpServer server;

    /** Erreur métier d'Odoo. */
    private static final class OdooError extends RuntimeException {
        final String name;

        OdooError(String name, String message) {
            super(message);
            this.name = name;
        }
    }

    public FakeOdooServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    /** Nombre d'appels à une méthode d'un modèle, sur l'un ou l'autre transport. */
    public long count(String model, String method) {
        return calls.stream().filter(c -> c.startsWith(model + "." + method + " ")).count();
    }

    private int major() {
        return Integer.parseInt(version.substring(0, version.indexOf('.')));
    }

    private void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        calls.add(
                path
                        + " db="
                        + ex.getRequestHeaders().getFirst("X-Odoo-Database")
                        + " auth="
                        + (auth == null ? "-" : auth.equals("bearer " + apiKey) ? "ok" : "ko"));
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (failWith != 0) {
            if (failWith == 503 || failWith == 429) {
                ex.getResponseHeaders().add("Retry-After", "120");
            }
            reply(ex, failWith, "{\"name\":\"werkzeug.exceptions.Error\",\"message\":\"down\"}");
            return;
        }
        if (path.equals("/web/version") && ex.getRequestMethod().equals("GET")) {
            if (major() < 18) {
                reply(ex, 404, "<html>Not Found</html>");
            } else {
                reply(
                        ex,
                        200,
                        "{\"version_info\":["
                                + major()
                                + ",0,0,\"final\",0,\"\"],\"version\":\""
                                + version
                                + "\"}");
            }
            return;
        }
        if (path.startsWith("/json/2/")) {
            json2(ex, path, auth, body);
            return;
        }
        if (path.equals("/jsonrpc")) {
            jsonRpc(ex, body);
            return;
        }
        reply(ex, 404, "<html>Not Found</html>");
    }

    private void json2(HttpExchange ex, String path, String auth, String body) throws IOException {
        if (major() < 19) {
            reply(ex, 404, "<html>Not Found</html>");
            return;
        }
        if (!("bearer " + apiKey).equals(auth)) {
            reply(
                    ex,
                    401,
                    "{\"name\":\"werkzeug.exceptions.Unauthorized\","
                            + "\"message\":\"Invalid apikey\",\"debug\":\"Traceback secret\"}");
            return;
        }
        String[] parts = path.substring("/json/2/".length()).split("/");
        JsonNode req = body.isBlank() ? json.createObjectNode() : json.readTree(body);
        JsonNode vals = req.path("vals_list").path(0);
        try {
            JsonNode out =
                    invoke(
                            parts[0],
                            parts[1],
                            req.path("domain"),
                            vals,
                            req.path("ids"),
                            req.path("context"));
            if (out == null) {
                reply(ex, 504, "Gateway Timeout");
                return;
            }
            if (parts[1].equals("create")) {
                ArrayNode list = json.createArrayNode();
                list.add(out);
                out = list;
            }
            reply(ex, 200, out.toString());
        } catch (OdooError e) {
            ObjectNode err = json.createObjectNode();
            err.put("name", e.name);
            err.put("message", e.getMessage());
            err.put("debug", "Traceback (most recent call last): secret");
            reply(ex, 422, err.toString());
        }
    }

    private void jsonRpc(HttpExchange ex, String body) throws IOException {
        JsonNode req = json.readTree(body);
        JsonNode params = req.path("params");
        String service = params.path("service").asText();
        String method = params.path("method").asText();
        JsonNode args = params.path("args");
        ObjectNode out = json.createObjectNode();
        out.put("jsonrpc", "2.0");
        out.put("id", req.path("id").asInt());
        if (service.equals("common") && method.equals("version")) {
            out.putObject("result").put("server_version", version);
        } else if (service.equals("common") && method.equals("authenticate")) {
            boolean ok =
                    database.equals(args.path(0).asText())
                            && login.equals(args.path(1).asText())
                            && apiKey.equals(args.path(2).asText());
            if (ok) {
                out.put("result", 7);
            } else {
                out.put("result", false);
            }
        } else if (service.equals("object") && method.equals("execute_kw")) {
            if (!apiKey.equals(args.path(2).asText()) || args.path(1).asInt() != 7) {
                error(out, "odoo.exceptions.AccessDenied", "Access Denied");
            } else {
                String model = args.path(3).asText();
                String m = args.path(4).asText();
                JsonNode positional = args.path(5);
                JsonNode kwargs = args.path(6);
                try {
                    JsonNode result =
                            invoke(
                                    model,
                                    m,
                                    positional.path(0),
                                    positional.path(0),
                                    positional.path(0),
                                    kwargs.path("context"));
                    if (result == null) {
                        reply(ex, 504, "Gateway Timeout");
                        return;
                    }
                    out.set("result", result);
                } catch (OdooError e) {
                    error(out, e.name, e.getMessage());
                }
            }
        } else {
            out.putObject("error").put("message", "unknown");
        }
        reply(ex, 200, out.toString());
    }

    private static void error(ObjectNode out, String name, String message) {
        ObjectNode error = out.putObject("error");
        error.put("code", 200);
        error.put("message", "Odoo Server Error");
        error.putObject("data").put("name", name).put("message", message);
    }

    // ---- Modèles ----

    /** Résultat de l'appel ; {@code null} : réponse perdue après avoir agi. */
    private JsonNode invoke(
            String model,
            String method,
            JsonNode domain,
            JsonNode vals,
            JsonNode ids,
            JsonNode context) {
        calls.add(model + "." + method + " ");
        return switch (model + "." + method) {
            case "res.partner.search_read" -> search(partners, domain);
            case "res.partner.create" -> createPartner(vals);
            case "account.move.search_read" -> search(moves, domain);
            case "account.move.create" -> createMove(vals);
            case "account.move.action_post" -> post(ids.path(0).asLong());
            case "account.payment.search_read" -> search(payments, domain);
            case "account.payment.register.create" -> createWizard(vals, context);
            case "account.payment.register.action_create_payments" ->
                    createPayment(ids.path(0).asLong());
            case "account.payment.action_draft" -> paymentState(ids.path(0).asLong(), "draft");
            case "account.payment.action_cancel" ->
                    paymentState(ids.path(0).asLong(), major() >= 18 ? "canceled" : "cancel");
            default -> {
                if (method.equals("search_read")) {
                    yield data(model);
                }
                throw new OdooError("odoo.exceptions.UserError", "Méthode inconnue " + method);
            }
        };
    }

    private JsonNode createPartner(JsonNode vals) {
        long id = ids.incrementAndGet();
        ObjectNode p = vals.deepCopy();
        p.put("id", id);
        partners.put(id, p);
        return json.getNodeFactory().numberNode(id);
    }

    private JsonNode createMove(JsonNode vals) {
        if (slowMoveCreateMs > 0) {
            try {
                Thread.sleep(slowMoveCreateMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        long id = ids.incrementAndGet();
        ObjectNode m = json.createObjectNode();
        m.put("id", id);
        m.put("move_type", vals.path("move_type").asText());
        m.put("ref", vals.path("ref").asText());
        m.put("partner_id", vals.path("partner_id").asLong());
        m.put("journal_id", vals.path("journal_id").asLong());
        m.put("invoice_date", vals.path("invoice_date").asText());
        m.set("reversed_entry_id", vals.path("reversed_entry_id"));
        m.put("state", "draft");
        m.put("name", false);
        BigDecimal untaxed = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        for (JsonNode command : vals.path("invoice_line_ids")) {
            JsonNode line = command.path(2);
            BigDecimal ht =
                    line.path("price_unit")
                            .decimalValue()
                            .multiply(BigDecimal.valueOf(line.path("quantity").asInt(1)))
                            .setScale(2, RoundingMode.HALF_UP);
            long taxId = line.path("tax_ids").path(0).path(2).path(0).asLong();
            BigDecimal rate = taxId == 13 ? BigDecimal.TEN : BigDecimal.valueOf(20);
            untaxed = untaxed.add(ht);
            tax = tax.add(ht.multiply(rate).movePointLeft(2).setScale(2, RoundingMode.HALF_UP));
        }
        if (totalsOffByOneCent) {
            tax = tax.add(new BigDecimal("0.01"));
        }
        BigDecimal total = untaxed.add(tax);
        m.put("amount_untaxed", untaxed);
        m.put("amount_tax", tax);
        m.put("amount_total", total);
        m.put("amount_residual", total);
        moves.put(id, m);
        if (loseNextMoveReply) {
            loseNextMoveReply = false;
            return null;
        }
        return json.getNodeFactory().numberNode(id);
    }

    private JsonNode post(long id) {
        ObjectNode m = moves.get(id);
        if (m == null) {
            throw new OdooError("odoo.exceptions.MissingError", "Record does not exist");
        }
        if (postError != null) {
            throw new OdooError("odoo.exceptions.UserError", postError);
        }
        if (!"posted".equals(m.path("state").asText())) {
            boolean refund = "out_refund".equals(m.path("move_type").asText());
            int n = refund ? refundNumbers.incrementAndGet() : invoiceNumbers.incrementAndGet();
            m.put("name", String.format("%s/2026/%05d", refund ? "RINV" : "INV", n));
            m.put("state", "posted");
        }
        return json.nullNode();
    }

    private JsonNode createWizard(JsonNode vals, JsonNode context) {
        long id = ids.incrementAndGet();
        ObjectNode w = vals.deepCopy();
        w.put("move_id", context.path("active_ids").path(0).asLong());
        wizards.put(id, w);
        return json.getNodeFactory().numberNode(id);
    }

    private JsonNode createPayment(long wizardId) {
        ObjectNode w = wizards.get(wizardId);
        long id = ids.incrementAndGet();
        ObjectNode p = json.createObjectNode();
        p.put("id", id);
        p.put(major() >= 18 ? "memo" : "ref", w.path("communication").asText());
        p.put("amount", w.path("amount").decimalValue());
        p.put("move_id", w.path("move_id").asLong());
        p.put("state", major() >= 18 ? "paid" : "posted");
        payments.put(id, p);
        ObjectNode m = moves.get(w.path("move_id").asLong());
        if (m != null) {
            BigDecimal left =
                    m.path("amount_residual")
                            .decimalValue()
                            .subtract(p.path("amount").decimalValue());
            m.put("amount_residual", left);
        }
        return json.createObjectNode().put("type", "ir.actions.act_window_close");
    }

    private JsonNode paymentState(long id, String state) {
        ObjectNode p = payments.get(id);
        if (p == null) {
            throw new OdooError("odoo.exceptions.MissingError", "Record does not exist");
        }
        p.put("state", state);
        return json.nullNode();
    }

    /** {@code search_read} : conditions {@code =}, {@code !=} et {@code in} sur les valeurs. */
    private ArrayNode search(Map<Long, ObjectNode> store, JsonNode domain) {
        ArrayNode out = json.createArrayNode();
        store.values().stream()
                .sorted((x, y) -> Long.compare(x.path("id").asLong(), y.path("id").asLong()))
                .filter(r -> matches(r, domain))
                .forEach(out::add);
        return out;
    }

    private static boolean matches(JsonNode r, JsonNode domain) {
        for (JsonNode c : domain) {
            String value = r.path(c.path(0).asText()).asText();
            String op = c.path(1).asText();
            JsonNode expected = c.path(2);
            boolean ok =
                    switch (op) {
                        case "=" -> value.equals(expected.asText());
                        case "!=" -> !value.equals(expected.asText());
                        case "in" -> {
                            boolean any = false;
                            for (JsonNode e : expected) {
                                any |= value.equals(e.asText());
                            }
                            yield any;
                        }
                        default -> true;
                    };
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private ArrayNode data(String model) {
        ArrayNode a = json.createArrayNode();
        switch (model) {
            case "res.company" -> {
                ObjectNode c = a.addObject();
                c.put("id", 1);
                c.put("name", "Agence du Port SARL");
                if (companyVat == null) {
                    c.put("vat", false);
                } else {
                    c.put("vat", companyVat);
                }
                c.put("company_registry", false);
                c.put("fiscalyear_lock_date", lockDate);
                c.put("tax_lock_date", false);
            }
            case "account.tax" -> {
                tax(a, 11, "TVA 20 %", 20.0, false);
                tax(a, 12, "TVA 20 % TTC", 20.0, true);
                tax(a, 13, "TVA 10 %", 10.0, false);
            }
            case "account.journal" -> {
                journal(a, 21, "Ventes", "VTE", "sale");
                journal(a, 22, "Banque", "BNK", "bank");
                journal(a, 23, "Caisse", "CSH", "cash");
            }
            case "product.product" -> {
                ObjectNode p = a.addObject();
                p.put("id", 31);
                p.put("name", "Honoraires de vente");
                p.put("default_code", "HON-V");
                ObjectNode q = a.addObject();
                q.put("id", 32);
                q.put("name", "Honoraires de location");
                q.put("default_code", false);
            }
            default -> a.addObject().put("id", 1);
        }
        return a;
    }

    private static void tax(ArrayNode a, int id, String name, double amount, boolean included) {
        ObjectNode t = a.addObject();
        t.put("id", id);
        t.put("name", name);
        t.put("amount", amount);
        t.put("price_include", included);
    }

    private static void journal(ArrayNode a, int id, String name, String code, String type) {
        ObjectNode j = a.addObject();
        j.put("id", id);
        j.put("name", name);
        j.put("code", code);
        j.put("type", type);
    }

    private static void reply(HttpExchange ex, int status, String body) throws IOException {
        byte[] out = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, out.length);
        ex.getResponseBody().write(out);
        ex.close();
    }
}
