package com.example.backend.esign;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * API eSignature de DocuSign (sans SDK) : jeton par clé privée (JWT Grant), envoi d'une enveloppe,
 * lecture du contrat signé et de son certificat. La clé, le jeton et les contrats ne sont jamais
 * journalisés.
 */
@Component
public class DocuSignClient {

    private static final Logger log = LoggerFactory.getLogger(DocuSignClient.class);

    /** En-tête PKCS#8 d'une clé RSA : version 0 et identifiant rsaEncryption. */
    private static final byte[] RSA_ALGORITHM =
            HexFormat.of().parseHex("020100300d06092a864886f70d0101010500");

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @Value("${docusign.integration-key:}")
    private String integrationKey;

    @Value("${docusign.user-id:}")
    private String userId;

    @Value("${docusign.account-id:}")
    private String accountId;

    @Value("${docusign.base-path:https://demo.docusign.net/restapi}")
    private String basePath;

    @Value("${docusign.private-key-path:}")
    private String privateKeyPath;

    @Value("${docusign.oauth-base-path:account-d.docusign.com}")
    private String oauthBasePath;

    public boolean configured() {
        return integrationKey != null && !integrationKey.isBlank();
    }

    /** Envoie l'enveloppe et rend son identifiant. */
    public String send(Map<String, Object> envelope) {
        try {
            HttpRequest.Builder request =
                    request("/envelopes")
                            .header("Content-Type", "application/json")
                            .POST(
                                    HttpRequest.BodyPublishers.ofByteArray(
                                            json.writeValueAsBytes(envelope)));
            String id =
                    json.readTree(call(request, "envoi de l'enveloppe"))
                            .path("envelopeId")
                            .asText("");
            if (id.isEmpty()) {
                throw unavailable("DocuSign n'a pas créé l'enveloppe.");
            }
            return id;
        } catch (IOException e) {
            throw unavailable("Réponse de DocuSign illisible.");
        }
    }

    /** Tous les documents signés de l'enveloppe, en un seul PDF. */
    public byte[] signedDocument(String envelopeId) {
        return pdf(envelopeId, "combined");
    }

    /** Certificat de signature (qui a signé, quand). */
    public byte[] certificate(String envelopeId) {
        return pdf(envelopeId, "certificate");
    }

    private byte[] pdf(String envelopeId, String document) {
        byte[] content =
                call(
                        request("/envelopes/" + enc(envelopeId) + "/documents/" + document).GET(),
                        "lecture du document signé");
        // Une page d'erreur ne doit jamais être rangée comme un contrat signé.
        if (!new String(content, 0, Math.min(content.length, 5), StandardCharsets.ISO_8859_1)
                .startsWith("%PDF")) {
            throw unavailable("DocuSign n'a pas rendu un PDF.");
        }
        return content;
    }

    private HttpRequest.Builder request(String path) {
        HttpRequest.Builder b =
                HttpRequest.newBuilder(
                        URI.create(basePath + "/v2.1/accounts/" + enc(accountId) + path));
        if (privateKeyPath != null && !privateKeyPath.isBlank()) {
            b.header("Authorization", "Bearer " + token());
        }
        return b;
    }

    private String token() {
        boolean withScheme = oauthBasePath.contains("://");
        String host = withScheme ? URI.create(oauthBasePath).getAuthority() : oauthBasePath;
        String url = (withScheme ? oauthBasePath : "https://" + oauthBasePath) + "/oauth/token";
        try {
            String form =
                    "grant_type="
                            + enc("urn:ietf:params:oauth:grant-type:jwt-bearer")
                            + "&assertion="
                            + enc(assertion(host));
            JsonNode answer =
                    json.readTree(
                            call(
                                    HttpRequest.newBuilder(URI.create(url))
                                            .header(
                                                    "Content-Type",
                                                    "application/x-www-form-urlencoded")
                                            .POST(HttpRequest.BodyPublishers.ofString(form)),
                                    "connexion"));
            String token = answer.path("access_token").asText("");
            if (token.isEmpty()) {
                throw unavailable("DocuSign n'a pas donné de jeton.");
            }
            return token;
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            log.error("Clé privée DocuSign illisible ({})", e.getClass().getSimpleName());
            throw unavailable("La clé privée DocuSign est illisible.");
        }
    }

    private String assertion(String audience) throws IOException, GeneralSecurityException {
        long now = Instant.now().getEpochSecond();
        String unsigned =
                base64Url(json.writeValueAsBytes(Map.of("alg", "RS256", "typ", "JWT")))
                        + "."
                        + base64Url(
                                json.writeValueAsBytes(
                                        Map.of(
                                                "iss",
                                                integrationKey,
                                                "sub",
                                                userId,
                                                "aud",
                                                audience,
                                                "iat",
                                                now,
                                                "exp",
                                                now + 3600,
                                                "scope",
                                                "signature impersonation")));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(privateKey(Files.readString(Path.of(privateKeyPath))));
        signature.update(unsigned.getBytes(StandardCharsets.US_ASCII));
        return unsigned + "." + base64Url(signature.sign());
    }

    /** Clé PEM, au format « RSA PRIVATE KEY » (celui de DocuSign) ou « PRIVATE KEY ». */
    static PrivateKey privateKey(String pem) throws GeneralSecurityException {
        byte[] der =
                Base64.getMimeDecoder().decode(pem.replaceAll("-----[A-Z ]+-----", "").strip());
        if (pem.contains("BEGIN RSA PRIVATE KEY")) {
            byte[] key = tagged(0x04, der);
            byte[] content = new byte[RSA_ALGORITHM.length + key.length];
            System.arraycopy(RSA_ALGORITHM, 0, content, 0, RSA_ALGORITHM.length);
            System.arraycopy(key, 0, content, RSA_ALGORITHM.length, key.length);
            der = tagged(0x30, content);
        }
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    private static byte[] tagged(int tag, byte[] content) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        out.write(0x82); // longueur sur deux octets : une clé RSA en fait toujours plus de 255
        out.write(content.length >> 8);
        out.write(content.length);
        out.writeBytes(content);
        return out.toByteArray();
    }

    private byte[] call(HttpRequest.Builder request, String step) {
        HttpResponse<byte[]> answer;
        try {
            answer =
                    http.send(
                            request.timeout(Duration.ofSeconds(60)).build(),
                            HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw unavailable("DocuSign injoignable (" + step + ").");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable("DocuSign injoignable (" + step + ").");
        }
        if (answer.statusCode() / 100 != 2) {
            log.error("DocuSign refuse : {} ({}) {}", step, answer.statusCode(), errorCode(answer));
            throw unavailable("DocuSign a refusé la demande (" + step + ").");
        }
        return answer.body();
    }

    /** Seul le code d'erreur est journalisé : le message peut citer un signataire. */
    private String errorCode(HttpResponse<byte[]> answer) {
        try {
            JsonNode body = json.readTree(answer.body());
            return body.path("errorCode").asText(body.path("error").asText(""));
        } catch (IOException e) {
            return "";
        }
    }

    private static ResponseStatusException unavailable(String reason) {
        return new ResponseStatusException(
                HttpStatus.BAD_GATEWAY, "ESIGN_PROVIDER_ERROR: " + reason);
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
