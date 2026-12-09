package com.example.backend.voice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * API REST Voice de Twilio (sans SDK) : lire un numéro du compte, lancer un appel. Le jeton et les
 * réponses ne sont jamais journalisés.
 */
@Component
public class TwilioVoiceClient {

    public record Number(String phoneNumber, String friendlyName, boolean voice) {}

    /** Twilio refuse le compte ou le jeton. */
    public static class AuthException extends RuntimeException {
        AuthException() {
            super("Twilio refuse ces identifiants.");
        }
    }

    public static class TwilioException extends RuntimeException {
        TwilioException(String message) {
            super(message);
        }
    }

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private String baseUrl;

    public TwilioVoiceClient(
            @Value("${twilio.api.base-url:https://api.twilio.com/2010-04-01}") String baseUrl) {
        this.baseUrl = baseUrl;
    }

    /** Pour les tests : faux Twilio. */
    void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public Optional<Number> number(String sid, String token, String e164) {
        JsonNode r =
                send(
                        HttpRequest.newBuilder(
                                        URI.create(
                                                baseUrl
                                                        + "/Accounts/"
                                                        + enc(sid)
                                                        + "/IncomingPhoneNumbers.json?PhoneNumber="
                                                        + enc(e164)))
                                .GET(),
                        sid,
                        token);
        for (JsonNode n : r.path("incoming_phone_numbers")) {
            if (e164.equals(n.path("phone_number").asText())) {
                return Optional.of(
                        new Number(
                                e164,
                                n.path("friendly_name").asText(null),
                                n.path("capabilities").path("voice").asBoolean(true)));
            }
        }
        return Optional.empty();
    }

    /**
     * Appelle {@code to} depuis {@code from} ; Twilio demande ensuite les instructions à {@code
     * twimlUrl}.
     */
    public String call(
            String sid, String token, String to, String from, String twimlUrl, String statusUrl) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("To", to);
        p.put("From", from);
        p.put("Url", twimlUrl);
        p.put("Method", "POST");
        p.put("StatusCallback", statusUrl);
        p.put("StatusCallbackMethod", "POST");
        p.put("Timeout", "25");
        String body =
                p.entrySet().stream()
                        .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                        .collect(Collectors.joining("&"));
        JsonNode r =
                send(
                        HttpRequest.newBuilder(
                                        URI.create(
                                                baseUrl + "/Accounts/" + enc(sid) + "/Calls.json"))
                                .header("Content-Type", "application/x-www-form-urlencoded")
                                .POST(HttpRequest.BodyPublishers.ofString(body)),
                        sid,
                        token);
        String callSid = r.path("sid").asText("");
        if (callSid.isEmpty()) {
            throw new TwilioException("Twilio n'a pas créé l'appel.");
        }
        return callSid;
    }

    private JsonNode send(HttpRequest.Builder b, String sid, String token) {
        String basic =
                Base64.getEncoder()
                        .encodeToString((sid + ":" + token).getBytes(StandardCharsets.UTF_8));
        HttpResponse<String> r;
        try {
            r =
                    http.send(
                            b.header("Authorization", "Basic " + basic)
                                    .timeout(Duration.ofSeconds(20))
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new TwilioException("Twilio injoignable.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TwilioException("Appel à Twilio interrompu.");
        }
        if (r.statusCode() == 401 || r.statusCode() == 403) {
            throw new AuthException();
        }
        if (r.statusCode() >= 300) {
            throw new TwilioException("Twilio a répondu " + r.statusCode() + ".");
        }
        try {
            return json.readTree(r.body());
        } catch (IOException e) {
            throw new TwilioException("Réponse illisible de Twilio.");
        }
    }

    private static String enc(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
    }
}
