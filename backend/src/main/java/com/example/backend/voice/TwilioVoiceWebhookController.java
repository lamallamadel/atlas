package com.example.backend.voice;

import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Rappels de Twilio pendant un appel (signés par X-Twilio-Signature). */
@RestController
@RequestMapping("/api/v1/webhooks/twilio/voice/{token}")
public class TwilioVoiceWebhookController {

    private final VoiceService service;

    public TwilioVoiceWebhookController(VoiceService service) {
        this.service = service;
    }

    @PostMapping(value = "/twiml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> twiml(
            @PathVariable String token,
            @RequestParam Map<String, String> params,
            @RequestHeader(value = "X-Twilio-Signature", required = false) String signature) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_XML)
                .body(service.twiml(token, params, signature));
    }

    @PostMapping(value = "/dial-status", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> dialStatus(
            @PathVariable String token,
            @RequestParam Map<String, String> params,
            @RequestHeader(value = "X-Twilio-Signature", required = false) String signature) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_XML)
                .body(service.dialStatus(token, params, signature));
    }

    @PostMapping("/status")
    public ResponseEntity<Void> status(
            @PathVariable String token,
            @RequestParam Map<String, String> params,
            @RequestHeader(value = "X-Twilio-Signature", required = false) String signature) {
        service.status(token, params, signature);
        return ResponseEntity.noContent().build();
    }
}
