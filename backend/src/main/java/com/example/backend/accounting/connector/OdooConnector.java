package com.example.backend.accounting.connector;

import com.example.backend.accounting.connector.AccountingEndpoint.Transport;
import com.example.backend.integrations.connections.IntegrationProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Odoo, sans SDK (D-CPT-02) : API JSON-2 pour Odoo 19 et plus ({@code POST
 * /json/2/<modèle>/<méthode>}, clé en {@code Authorization: bearer}, base en {@code
 * X-Odoo-Database}), JSON-RPC ({@code execute_kw}) pour Odoo 17 et 18. La version se lit par
 * {@code GET /web/version}, sinon par JSON-RPC. Sur Odoo Online, l'API n'est ouverte qu'avec la
 * formule Custom : un refus sur un hôte {@code *.odoo.com} l'explique.
 *
 * <p>La clé ne sort jamais d'ici : ni dans un message, ni dans un journal.
 */
@Component
public class OdooConnector implements AccountingConnector {

    static final int MIN_MAJOR = 17;
    static final int JSON2_FROM = 19;
    private static final String AGENT = "Atlas-Immobilier";
    private static final int MESSAGE_MAX = 300;

    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final AccountingUrlPolicy urls;

    public OdooConnector(AccountingUrlPolicy urls) {
        this.urls = urls;
    }

    @Override
    public IntegrationProvider provider() {
        return IntegrationProvider.ODOO;
    }

    @Override
    public AccountingProbe check(AccountingEndpoint endpoint) {
        String base = urls.check(endpoint.baseUrl());
        if (blank(endpoint.apiKey())) {
            throw new AccountingRejection("ACCOUNTING_KEY_REQUIRED", "Saisissez la clé d'API.");
        }
        String version = version(base);
        int major = major(version);
        if (major < MIN_MAJOR) {
            throw new AccountingRejection(
                    "ACCOUNTING_VERSION_UNSUPPORTED",
                    "Odoo " + version + " n'est pas pris en charge : il faut Odoo 17 ou plus.");
        }
        Transport transport = major >= JSON2_FROM ? Transport.ODOO_JSON2 : Transport.ODOO_JSONRPC;
        Long uid = null;
        AccountingEndpoint e =
                new AccountingEndpoint(
                        base,
                        endpoint.database(),
                        endpoint.login(),
                        endpoint.apiKey(),
                        transport,
                        null);
        if (transport == Transport.ODOO_JSONRPC) {
            if (blank(endpoint.login()) || blank(endpoint.database())) {
                throw new AccountingRejection(
                        "ACCOUNTING_LOGIN_REQUIRED",
                        "Avec Odoo "
                                + version
                                + ", indiquez aussi la base et l'identifiant de l'utilisateur"
                                + " technique.");
            }
            uid = authenticate(e);
            e = e.withTransport(transport, uid);
        }
        JsonNode companies =
                searchRead(
                        e,
                        "res.company",
                        List.of(),
                        List.of(
                                "id",
                                "name",
                                "vat",
                                "company_registry",
                                "fiscalyear_lock_date",
                                "tax_lock_date"),
                        1);
        if (!companies.isArray() || companies.isEmpty()) {
            throw rightsMissing();
        }
        // Les droits : l'utilisateur technique lit les objets dont la facturation a besoin.
        for (String model :
                List.of("account.move", "account.tax", "account.journal", "product.product")) {
            searchRead(e, model, List.of(), List.of("id"), 1);
        }
        JsonNode c = companies.get(0);
        return new AccountingProbe(
                version,
                transport,
                uid,
                c.path("id").asLong(),
                text(c.get("name")),
                text(c.get("vat")),
                text(c.get("company_registry")),
                date(c.get("fiscalyear_lock_date")),
                date(c.get("tax_lock_date")));
    }

    @Override
    public AccountingSetup readSetup(AccountingEndpoint e) {
        urls.check(e.baseUrl());
        List<AccountingSetup.Tax> taxes = new ArrayList<>();
        for (JsonNode t :
                searchRead(
                        e,
                        "account.tax",
                        List.of(
                                List.of("type_tax_use", "=", "sale"),
                                List.of("amount_type", "=", "percent")),
                        List.of("id", "name", "amount", "price_include"),
                        500)) {
            taxes.add(
                    new AccountingSetup.Tax(
                            t.path("id").asLong(),
                            text(t.get("name")),
                            t.path("amount").asDouble(),
                            t.path("price_include").asBoolean(false)));
        }
        List<AccountingSetup.Journal> journals = new ArrayList<>();
        for (JsonNode j :
                searchRead(
                        e,
                        "account.journal",
                        List.of(List.of("type", "in", List.of("sale", "bank", "cash"))),
                        List.of("id", "name", "code", "type"),
                        500)) {
            journals.add(
                    new AccountingSetup.Journal(
                            j.path("id").asLong(),
                            text(j.get("name")),
                            text(j.get("code")),
                            text(j.get("type"))));
        }
        List<AccountingSetup.Product> products = new ArrayList<>();
        for (JsonNode p :
                searchRead(
                        e,
                        "product.product",
                        List.of(List.of("sale_ok", "=", true)),
                        List.of("id", "name", "default_code"),
                        500)) {
            products.add(
                    new AccountingSetup.Product(
                            p.path("id").asLong(),
                            text(p.get("name")),
                            text(p.get("default_code"))));
        }
        JsonNode companies =
                searchRead(
                        e,
                        "res.company",
                        List.of(),
                        List.of("id", "fiscalyear_lock_date", "tax_lock_date"),
                        1);
        JsonNode c = companies.isArray() && !companies.isEmpty() ? companies.get(0) : null;
        return new AccountingSetup(
                taxes,
                journals,
                products,
                c == null ? null : date(c.get("fiscalyear_lock_date")),
                c == null ? null : date(c.get("tax_lock_date")));
    }

    // ---- Transport ----

    /** {@code search_read} sur l'un ou l'autre transport. */
    JsonNode searchRead(
            AccountingEndpoint e,
            String model,
            List<?> domain,
            List<String> fields,
            int limit) {
        if (e.transport() == Transport.ODOO_JSON2) {
            ObjectNode body = json.createObjectNode();
            body.set("domain", json.valueToTree(domain));
            body.set("fields", json.valueToTree(fields));
            body.put("limit", limit);
            return json2(e, model, "search_read", body);
        }
        ObjectNode kwargs = json.createObjectNode();
        kwargs.set("fields", json.valueToTree(fields));
        kwargs.put("limit", limit);
        return executeKw(e, model, "search_read", List.of(domain), kwargs);
    }

    private String version(String base) {
        HttpResponse<String> r =
                send(
                        HttpRequest.newBuilder(URI.create(base + "/web/version"))
                                .header("User-Agent", AGENT)
                                .GET(),
                        base);
        if (r.statusCode() == 200) {
            String v = text(read(r.body()).get("version"));
            if (v != null) {
                return v;
            }
        }
        if (r.statusCode() >= 500 || r.statusCode() == 429) {
            throw unavailable(r);
        }
        // Odoo 17 : pas de /web/version, la version passe par JSON-RPC.
        JsonNode v = rpc(base, "common", "version", List.of());
        String server = text(v.get("server_version"));
        if (server == null) {
            throw new AccountingRejection(
                    "ACCOUNTING_NOT_ODOO", "Cette adresse ne répond pas comme un serveur Odoo.");
        }
        return server;
    }

    private long authenticate(AccountingEndpoint e) {
        JsonNode uid =
                rpc(
                        e.baseUrl(),
                        "common",
                        "authenticate",
                        List.of(e.database(), e.login(), e.apiKey(), json.createObjectNode()));
        if (!uid.isNumber() || uid.asLong() <= 0) {
            throw keyRefused(e.baseUrl());
        }
        return uid.asLong();
    }

    private JsonNode executeKw(
            AccountingEndpoint e, String model, String method, List<?> args, ObjectNode kwargs) {
        List<Object> params = new ArrayList<>();
        params.add(e.database());
        params.add(e.remoteUserId());
        params.add(e.apiKey());
        params.add(model);
        params.add(method);
        params.add(args);
        params.add(kwargs);
        return rpc(e.baseUrl(), "object", "execute_kw", params);
    }

    private JsonNode rpc(String base, String service, String method, List<?> args) {
        ObjectNode body = json.createObjectNode();
        body.put("jsonrpc", "2.0");
        body.put("method", "call");
        body.put("id", 1);
        ObjectNode params = body.putObject("params");
        params.put("service", service);
        params.put("method", method);
        params.set("args", json.valueToTree(args));
        HttpResponse<String> r =
                send(
                        HttpRequest.newBuilder(URI.create(base + "/jsonrpc"))
                                .header("Content-Type", "application/json; charset=utf-8")
                                .header("User-Agent", AGENT)
                                .POST(HttpRequest.BodyPublishers.ofString(body.toString())),
                        base);
        if (r.statusCode() != 200) {
            throw httpError(r, base);
        }
        JsonNode reply = read(r.body());
        JsonNode error = reply.get("error");
        if (error != null && !error.isNull()) {
            throw rpcError(error, base);
        }
        return reply.path("result");
    }

    private JsonNode json2(AccountingEndpoint e, String model, String method, ObjectNode body) {
        HttpRequest.Builder b =
                HttpRequest.newBuilder(
                                URI.create(e.baseUrl() + "/json/2/" + model + "/" + method))
                        .header("Authorization", "bearer " + e.apiKey())
                        .header("Content-Type", "application/json; charset=utf-8")
                        .header("User-Agent", AGENT)
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString()));
        if (!blank(e.database())) {
            b.header("X-Odoo-Database", e.database());
        }
        HttpResponse<String> r = send(b, e.baseUrl());
        if (r.statusCode() != 200) {
            throw httpError(r, e.baseUrl());
        }
        return read(r.body());
    }

    private HttpResponse<String> send(HttpRequest.Builder request, String base) {
        // Repris avant chaque appel : un nom peut changer d'adresse entre deux appels.
        urls.check(base);
        try {
            return http.send(
                    request.timeout(Duration.ofSeconds(20)).build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AccountingUnavailable("Odoo ne répond pas.", null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AccountingUnavailable("Appel à Odoo interrompu.", null);
        }
    }

    // ---- Erreurs ----

    private RuntimeException httpError(HttpResponse<String> r, String base) {
        int status = r.statusCode();
        if (status >= 500 || status == 429 || status == 408) {
            return unavailable(r);
        }
        if (status == 401) {
            return keyRefused(base);
        }
        if (status == 403) {
            return odooOnline(base) ? apiClosed() : rightsMissing();
        }
        JsonNode body = readQuietly(r.body());
        String name = text(body.get("name"));
        String message = text(body.get("message"));
        return classify(name, message, base, status == 404);
    }

    private RuntimeException rpcError(JsonNode error, String base) {
        JsonNode data = error.path("data");
        String name = text(data.get("name"));
        String message = text(data.get("message"));
        if (message == null) {
            message = text(error.get("message"));
        }
        return classify(name, message, base, false);
    }

    private RuntimeException classify(String name, String message, String base, boolean notFound) {
        String n = name == null ? "" : name;
        String m = message == null ? "" : message.toLowerCase(Locale.ROOT);
        if (n.endsWith("AccessDenied") || m.contains("invalid apikey")) {
            return keyRefused(base);
        }
        if (n.endsWith("AccessError")) {
            return rightsMissing();
        }
        if (m.contains("database") && (m.contains("not exist") || m.contains("not found"))) {
            return new AccountingRejection(
                    "ACCOUNTING_DATABASE_UNKNOWN", "Odoo ne connaît pas cette base de données.");
        }
        if (m.contains("custom") && m.contains("plan")) {
            return apiClosed();
        }
        if (notFound) {
            return new AccountingRejection(
                    "ACCOUNTING_MODULE_MISSING",
                    "Odoo ne trouve pas les objets de facturation : vérifiez la base et que"
                            + " l'application Facturation est installée.");
        }
        return new AccountingRejection(
                "ACCOUNTING_REJECTED",
                "Odoo a refusé la demande"
                        + (message == null ? "." : " : " + shorten(message)));
    }

    private static AccountingUnavailable unavailable(HttpResponse<String> r) {
        Duration wait =
                r.headers()
                        .firstValue("Retry-After")
                        .map(
                                v -> {
                                    try {
                                        return Duration.ofSeconds(Long.parseLong(v.trim()));
                                    } catch (NumberFormatException e) {
                                        return null;
                                    }
                                })
                        .orElse(null);
        return new AccountingUnavailable(
                "Odoo est momentanément indisponible (" + r.statusCode() + ").", wait);
    }

    private AccountingRejection keyRefused(String base) {
        return new AccountingRejection(
                "ACCOUNTING_KEY_REFUSED",
                odooOnline(base)
                        ? "Odoo refuse la clé d'API : elle est fausse, expirée ou révoquée, ou"
                                + " l'API n'est pas ouverte (sur Odoo Online, seule la formule"
                                + " Custom l'ouvre)."
                        : "Odoo refuse la clé d'API : elle est fausse, expirée ou révoquée.");
    }

    private static AccountingRejection apiClosed() {
        return new AccountingRejection(
                "ACCOUNTING_API_CLOSED",
                "L'API d'Odoo est fermée pour cette base : sur Odoo Online, seule la formule Custom"
                        + " l'ouvre.");
    }

    private static AccountingRejection rightsMissing() {
        return new AccountingRejection(
                "ACCOUNTING_RIGHTS_MISSING",
                "L'utilisateur technique d'Odoo n'a pas les droits nécessaires : donnez-lui l'accès"
                        + " Facturation (lecture et création des factures, clients et paiements).");
    }

    private static boolean odooOnline(String base) {
        String host = URI.create(base).getHost();
        return host != null && host.toLowerCase(Locale.ROOT).endsWith(".odoo.com");
    }

    // ---- Lecture ----

    private JsonNode read(String body) {
        try {
            return json.readTree(body);
        } catch (IOException e) {
            throw new AccountingRejection(
                    "ACCOUNTING_NOT_ODOO", "Cette adresse ne répond pas comme un serveur Odoo.");
        }
    }

    private JsonNode readQuietly(String body) {
        try {
            JsonNode n = json.readTree(body == null ? "" : body);
            return n == null ? json.createObjectNode() : n;
        } catch (IOException e) {
            return json.createObjectNode();
        }
    }

    static int major(String version) {
        String digits = version == null ? "" : version.replaceAll("^\\D*", "");
        int end = 0;
        while (end < digits.length() && Character.isDigit(digits.charAt(end))) {
            end++;
        }
        return end == 0 ? 0 : Integer.parseInt(digits.substring(0, end));
    }

    /** Odoo écrit {@code false} pour une valeur vide. */
    private static String text(JsonNode n) {
        if (n == null || n.isNull() || n.isBoolean() || n.isMissingNode()) {
            return null;
        }
        if (n.isArray()) {
            return n.size() > 1 ? text(n.get(1)) : null;
        }
        String s = n.asText();
        return s.isBlank() ? null : s;
    }

    private static LocalDate date(JsonNode n) {
        String s = text(n);
        if (s == null) {
            return null;
        }
        try {
            return LocalDate.parse(s.length() > 10 ? s.substring(0, 10) : s);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String shorten(String s) {
        String one = s.replaceAll("\\s+", " ").trim();
        return one.length() > MESSAGE_MAX ? one.substring(0, MESSAGE_MAX) + "…" : one;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
