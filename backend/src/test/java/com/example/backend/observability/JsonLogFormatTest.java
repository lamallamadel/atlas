package com.example.backend.observability;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Map;
import net.logstash.logback.encoder.LogstashEncoder;
import org.junit.jupiter.api.Test;

/** Champs des journaux JSON de production : Kibana et les alertes les lisent par leur nom. */
class JsonLogFormatTest {

    @Test
    void uneLigneGardeLesChampsLusParKibana() throws Exception {
        LoggerContext context = new LoggerContext();
        LogstashEncoder encoder = new LogstashEncoder();
        encoder.setContext(context);
        encoder.setCustomFields("{\"service\":\"backend\",\"env\":\"prod\"}");
        encoder.start();
        Logger logger = context.getLogger("com.example.backend.Test");
        LoggingEvent event =
                new LoggingEvent(
                        Logger.FQCN,
                        logger,
                        Level.ERROR,
                        "Échec du dossier {}",
                        new IllegalStateException("cause"),
                        new Object[] {42});
        event.setThreadName("http-1");
        event.setMDCPropertyMap(Map.of("correlationId", "c-1", "orgId", "ORG-001"));

        String line = new String(encoder.encode(event), StandardCharsets.UTF_8);
        JsonNode json = new ObjectMapper().readTree(line);

        assertThat(line.strip()).doesNotContain("\n");
        assertThat(OffsetDateTime.parse(json.get("@timestamp").asText())).isNotNull();
        assertThat(json.get("@version").asText()).isEqualTo("1");
        assertThat(json.get("message").asText()).isEqualTo("Échec du dossier 42");
        assertThat(json.get("logger_name").asText()).isEqualTo("com.example.backend.Test");
        assertThat(json.get("thread_name").asText()).isEqualTo("http-1");
        assertThat(json.get("level").asText()).isEqualTo("ERROR");
        assertThat(json.get("level_value").isInt()).isTrue();
        assertThat(json.get("stack_trace").asText()).contains("IllegalStateException: cause");
        assertThat(json.get("correlationId").asText()).isEqualTo("c-1");
        assertThat(json.get("orgId").asText()).isEqualTo("ORG-001");
        assertThat(json.get("service").asText()).isEqualTo("backend");
        assertThat(json.get("env").asText()).isEqualTo("prod");
    }
}
