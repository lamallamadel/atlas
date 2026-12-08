package com.example.backend.esign;

import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.SignatureRequestRepository;
import com.example.backend.service.ESignatureService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * DocuSign Connect : état des enveloppes (envoyée, vue, signée, terminée, refusée, annulée).
 *
 * <p>Public comme les autres webhooks ({@code /api/v1/webhooks/**}), mais chaque appel doit porter
 * la signature HMAC de DocuSign ({@code X-DocuSign-Signature-1}, clé Connect {@code
 * DOCUSIGN_CONNECT_HMAC_KEY}) ; sans clé configurée, rien n'est accepté. L'agence est celle de
 * l'enveloppe, jamais une valeur du message. Remplace {@code POST /api/v1/esignature/webhook} (lot
 * T4) : connexion exigée, donc injoignable pour DocuSign, et ouvert à un agent qui voulait déclarer
 * un contrat « signé ».
 */
@RestController
@RequestMapping("/api/v1/webhooks/docusign")
public class DocuSignWebhookController {

    private static final Logger log = LoggerFactory.getLogger(DocuSignWebhookController.class);

    private final SignatureRequestRepository requests;
    private final ESignatureService eSignatureService;
    private final OrgScope orgScope;
    private final ObjectMapper objectMapper;

    @Value("${docusign.connect.hmac-key:${DOCUSIGN_CONNECT_HMAC_KEY:}}")
    private String hmacKey;

    public DocuSignWebhookController(
            SignatureRequestRepository requests,
            ESignatureService eSignatureService,
            OrgScope orgScope,
            ObjectMapper objectMapper) {
        this.requests = requests;
        this.eSignatureService = eSignatureService;
        this.orgScope = orgScope;
        this.objectMapper = objectMapper;
    }

    @PostMapping
    public ResponseEntity<Map<String, String>> receive(
            @RequestHeader(value = "X-DocuSign-Signature-1", required = false) String signature,
            @RequestBody String payload)
            throws Exception {
        if (hmacKey == null || hmacKey.isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "DocuSign Connect n'est pas configuré"));
        }
        if (signature == null || !validSignature(payload, signature)) {
            log.warn("Webhook DocuSign refusé : signature absente ou invalide");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "signature invalide"));
        }
        JsonNode body = objectMapper.readTree(payload);
        String event = body.path("event").asText("");
        // Connect JSON : data.envelopeId ; ancien format : envelopeId au premier niveau.
        String envelopeId = body.path("data").path("envelopeId").asText(null);
        if (envelopeId == null) {
            envelopeId = body.path("envelopeId").asText(null);
        }
        if (envelopeId == null || event.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "événement incomplet"));
        }
        String envelope = envelopeId;
        String orgId =
                orgScope.unfiltered(
                        () ->
                                requests.findFirstByEnvelopeId(envelope)
                                        .map(r -> r.getOrgId())
                                        .orElse(null));
        if (orgId == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "enveloppe inconnue"));
        }
        orgScope.as(
                orgId,
                () -> {
                    try {
                        eSignatureService.handleWebhookEvent(envelope, event, orgId, payload);
                    } catch (RuntimeException e) {
                        throw e;
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                    return null;
                });
        return ResponseEntity.ok(Map.of("status", "processed"));
    }

    private boolean validSignature(String payload, String signature) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(hmacKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String expected =
                Base64.getEncoder()
                        .encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.trim().getBytes(StandardCharsets.UTF_8));
    }
}
