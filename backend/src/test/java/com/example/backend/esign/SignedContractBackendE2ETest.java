package com.example.backend.esign;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.DocumentEntity;
import com.example.backend.entity.SignatureRequestEntity;
import com.example.backend.entity.enums.SignatureStatus;
import com.example.backend.repository.DocumentRepository;
import com.example.backend.repository.SignatureRequestRepository;
import com.example.backend.service.FileStorageStrategy;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.sun.net.httpserver.HttpServer;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Contrat signé et modèle de contrat, avec un faux DocuSign local. Avant : la fiche du contrat signé
 * était créée sans que le PDF soit écrit nulle part.
 */
@BackendE2ETest
class SignedContractBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-ESIGN-PDF";
    private static final String KEY = "clé-connect-de-test";
    private static final byte[] CONTRACT = "%PDF contrat signé".getBytes(StandardCharsets.UTF_8);
    private static final byte[] CERTIFICATE = "%PDF certificat".getBytes(StandardCharsets.UTF_8);
    private static final byte[] TEMPLATE = "%PDF modèle".getBytes(StandardCharsets.UTF_8);

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private SignatureRequestRepository requests;
    @Autowired private DocumentRepository documents;
    @Autowired private DocuSignWebhookController webhook;
    @Autowired private DocuSignClient client;
    @Autowired private FileStorageStrategy fileStorageStrategy;

    private final List<String> sent = new CopyOnWriteArrayList<>();
    private byte[] contract = CONTRACT;
    private KeyPair keys;
    @TempDir private Path folder;
    private HttpServer docuSign;
    private Map<String, Object> before;
    private Long dossierId;

    @BeforeEach
    void docuSignAnswers() throws Exception {
        docuSign = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        docuSign.createContext(
                "/",
                exchange -> {
                    String path = exchange.getRequestURI().getPath();
                    byte[] answer;
                    if (path.equals("/oauth/token")) {
                        String form =
                                URLDecoder.decode(
                                        new String(exchange.getRequestBody().readAllBytes()),
                                        StandardCharsets.UTF_8);
                        boolean valid = validAssertion(form);
                        answer = "{\"access_token\":\"jeton\",\"expires_in\":3600}".getBytes();
                        exchange.sendResponseHeaders(valid ? 200 : 400, answer.length);
                        exchange.getResponseBody().write(answer);
                        exchange.close();
                        return;
                    }
                    if (!"Bearer jeton"
                                    .equals(exchange.getRequestHeaders().getFirst("Authorization"))
                            || !path.startsWith("/restapi/v2.1/accounts/compte/envelopes")) {
                        exchange.sendResponseHeaders(401, -1);
                        exchange.close();
                        return;
                    }
                    String type = "application/pdf";
                    if (path.endsWith("/documents/combined")) {
                        answer = contract;
                    } else if (path.endsWith("/documents/certificate")) {
                        answer = CERTIFICATE;
                    } else {
                        sent.add(
                                new String(
                                        exchange.getRequestBody().readAllBytes(),
                                        StandardCharsets.UTF_8));
                        answer = "{\"envelopeId\":\"env-envoyee\"}".getBytes(StandardCharsets.UTF_8);
                        type = "application/json";
                    }
                    exchange.getResponseHeaders().add("Content-Type", type);
                    exchange.sendResponseHeaders(200, answer.length);
                    exchange.getResponseBody().write(answer);
                    exchange.close();
                });
        docuSign.start();
        before =
                Map.of(
                        "basePath",
                        ReflectionTestUtils.getField(client, "basePath"),
                        "accountId",
                        ReflectionTestUtils.getField(client, "accountId"),
                        "integrationKey",
                        ReflectionTestUtils.getField(client, "integrationKey"),
                        "userId",
                        ReflectionTestUtils.getField(client, "userId"),
                        "privateKeyPath",
                        ReflectionTestUtils.getField(client, "privateKeyPath"),
                        "oauthBasePath",
                        ReflectionTestUtils.getField(client, "oauthBasePath"));
        String fake = "http://127.0.0.1:" + docuSign.getAddress().getPort();
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keys = generator.generateKeyPair();
        Path pem = folder.resolve("docusign.pem");
        // DocuSign donne une clé « RSA PRIVATE KEY » : la clé PKCS#8 sans ses 26 octets d'en-tête.
        byte[] pkcs8 = keys.getPrivate().getEncoded();
        Files.writeString(
                pem,
                "-----BEGIN RSA PRIVATE KEY-----\n"
                        + Base64.getMimeEncoder()
                                .encodeToString(Arrays.copyOfRange(pkcs8, 26, pkcs8.length))
                        + "\n-----END RSA PRIVATE KEY-----\n");
        ReflectionTestUtils.setField(client, "privateKeyPath", pem.toString());
        ReflectionTestUtils.setField(client, "oauthBasePath", fake);
        ReflectionTestUtils.setField(client, "userId", "utilisateur");
        ReflectionTestUtils.setField(
                client,
                "basePath",
                fake + "/restapi");
        ReflectionTestUtils.setField(client, "accountId", "compte");
        ReflectionTestUtils.setField(client, "integrationKey", "cle");
        ReflectionTestUtils.setField(webhook, "hmacKey", KEY);
        dossierId =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(A)
                        .withLeadName("Signataire")
                        .persist()
                        .getId();
    }

    @AfterEach
    void stop() {
        docuSign.stop(0);
        before.forEach((field, value) -> ReflectionTestUtils.setField(client, field, value));
        TenantContext.clear();
    }

    private boolean validAssertion(String form) {
        try {
            String[] jwt = form.substring(form.indexOf("assertion=") + 10).split("\\.");
            Signature check = Signature.getInstance("SHA256withRSA");
            check.initVerify(keys.getPublic());
            check.update((jwt[0] + "." + jwt[1]).getBytes(StandardCharsets.US_ASCII));
            var claims = objectMapper.readTree(Base64.getUrlDecoder().decode(jwt[1]));
            return form.startsWith("grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&")
                    && check.verify(Base64.getUrlDecoder().decode(jwt[2]))
                    && claims.path("iss").asText().equals("cle")
                    && claims.path("sub").asText().equals("utilisateur")
                    && claims.path("aud").asText().startsWith("127.0.0.1:")
                    && claims.path("scope").asText().equals("signature impersonation");
        } catch (Exception e) {
            return false;
        }
    }

    private Long sentRequest() {
        SignatureRequestEntity r = new SignatureRequestEntity();
        r.setOrgId(A);
        r.setDossierId(dossierId);
        r.setEnvelopeId("env-pdf-1");
        r.setStatus(SignatureStatus.SENT);
        r.setSigners("[]");
        r.setSubject("Mandat exclusif");
        return requests.saveAndFlush(r).getId();
    }

    private ResultActions completed() throws Exception {
        String body = "{\"event\":\"envelope-completed\",\"data\":{\"envelopeId\":\"env-pdf-1\"}}";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature =
                Base64.getEncoder()
                        .encodeToString(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        return mockMvc.perform(
                post("/api/v1/webhooks/docusign")
                        .header("X-DocuSign-Signature-1", signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private byte[] stored(String path) throws Exception {
        try (InputStream in = fileStorageStrategy.retrieve(path)) {
            return in.readAllBytes();
        }
    }

    @Test
    void signedContractIsKeptAndDownloadable_onceEvenWhenDocuSignRepeatsItself() throws Exception {
        Long requestId = sentRequest();

        completed().andExpect(status().isOk());

        TenantContext.setOrgId(A);
        SignatureRequestEntity after = requests.findById(requestId).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(SignatureStatus.COMPLETED);
        Long documentId = after.getSignedDocumentId();
        assertThat(stored(after.getCertificatePath())).isEqualTo(CERTIFICATE);
        mockMvc.perform(
                        get("/api/v1/documents/" + documentId + "/download")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-a", "AGENT")))
                .andExpect(status().isOk())
                .andExpect(content().bytes(CONTRACT));

        completed().andExpect(status().isOk());
        TenantContext.setOrgId(A);
        assertThat(requests.findById(requestId).orElseThrow().getSignedDocumentId())
                .isEqualTo(documentId);
        assertThat(documents.findAll().stream().filter(d -> A.equals(d.getOrgId())))
                .extracting(DocumentEntity::getId)
                .containsExactly(documentId);
    }

    @Test
    void anAnswerThatIsNotAPdfIsNeverKeptAsASignedContract() throws Exception {
        sentRequest();
        contract = "<html>erreur</html>".getBytes(StandardCharsets.UTF_8);

        completed().andExpect(status().isBadGateway());

        TenantContext.setOrgId(A);
        assertThat(documents.findAll().stream().filter(d -> A.equals(d.getOrgId()))).isEmpty();
    }

    @Test
    void contractTemplateGoesToTheStorageAndToDocuSign() throws Exception {
        String created =
                mockMvc.perform(
                                multipart("/api/v1/esignature/templates")
                                        .file(
                                                new MockMultipartFile(
                                                        "file",
                                                        "mandat.pdf",
                                                        "application/pdf",
                                                        TEMPLATE))
                                        .param("templateName", "Mandat exclusif")
                                        .param("templateType", "MANDATE")
                                        .header(TENANT_HEADER, A)
                                        .header("X-User-Id", "admin-a")
                                        .with(asUser(A, "admin-a", "ADMIN")))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        var template = objectMapper.readTree(created);
        assertThat(stored(template.get("storagePath").asText())).isEqualTo(TEMPLATE);

        String request =
                mockMvc.perform(
                                post("/api/v1/esignature/signature-requests")
                                        .header(TENANT_HEADER, A)
                                        .header("X-User-Id", "agent-a")
                                        .with(asUser(A, "agent-a", "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                objectMapper.writeValueAsString(
                                                        Map.of(
                                                                "dossierId",
                                                                dossierId,
                                                                "templateId",
                                                                template.get("id").asLong(),
                                                                "subject",
                                                                "Signature du mandat",
                                                                "signers",
                                                                List.of(
                                                                        Map.of(
                                                                                "name",
                                                                                "Nadia I.",
                                                                                "email",
                                                                                "nadia@exemple.ma"))))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        mockMvc.perform(
                        post("/api/v1/esignature/signature-requests/"
                                        + objectMapper.readTree(request).get("id").asLong()
                                        + "/send")
                                .header(TENANT_HEADER, A)
                                .header("X-User-Id", "agent-a")
                                .with(asUser(A, "agent-a", "AGENT")))
                .andExpect(status().isOk());
        assertThat(sent).singleElement().asString().contains(Base64.getEncoder().encodeToString(TEMPLATE));
    }
}
