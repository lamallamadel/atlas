package com.example.backend.accounting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Faux Odoo local pour les tests (SF-25) : {@code GET /web/version}, API JSON-2 ({@code POST
 * /json/2/<modèle>/search_read}, clé en {@code bearer}) et JSON-RPC ({@code /jsonrpc}, {@code
 * common.version}, {@code common.authenticate}, {@code object.execute_kw}). Version, clé, panne et
 * données se règlent par ses champs publics.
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

    /** Chemin, en-tête de base et forme d'authentification de chaque appel, sans la clé. */
    public final List<String> calls = new CopyOnWriteArrayList<>();

    private final ObjectMapper json = new ObjectMapper();
    private final HttpServer server;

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
            reply(ex, 200, data(parts[0]).toString());
            return;
        }
        if (path.equals("/jsonrpc")) {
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
                    ObjectNode error = out.putObject("error");
                    error.put("code", 200);
                    error.put("message", "Odoo Server Error");
                    error.putObject("data")
                            .put("name", "odoo.exceptions.AccessDenied")
                            .put("message", "Access Denied");
                } else {
                    out.set("result", data(args.path(3).asText()));
                }
            } else {
                out.putObject("error").put("message", "unknown");
            }
            reply(ex, 200, out.toString());
            return;
        }
        reply(ex, 404, "<html>Not Found</html>");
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
