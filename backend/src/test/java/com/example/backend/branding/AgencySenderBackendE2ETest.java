package com.example.backend.branding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.EmailProviderConfig;
import com.example.backend.repository.EmailProviderConfigRepository;
import com.example.backend.support.AgencyStates;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-13, EX-MB-006 : l'administrateur relie le serveur d'e-mail de l'agence ({@code
 * /api/v1/agency/email-sender}) et les e-mails clients partent de son adresse. Le mot de passe est
 * chiffré et jamais renvoyé ; le serveur ne vise jamais le réseau interne. L'essai passe par {@link
 * SmtpTester}, remplacé ici (aucun vrai réseau). Pas de module ; pas de dossier, donc ni « mes
 * dossiers » ni rejeu (un second enregistrement remplace le premier, testé).
 */
@BackendE2ETest
class AgencySenderBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-SENDER-A";
    private static final String B = "ORG-SENDER-B";
    private static final String BASE = "/api/v1/agency/email-sender";
    // Valeur tirée au hasard : aucun identifiant réel dans le dépôt.
    private static final String SECRET = "essai-" + java.util.UUID.randomUUID();

    @Autowired private EmailProviderConfigRepository configs;
    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;
    @MockitoBean private SmtpTester tester;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
    }

    private ResultActions save(String agency, String role, Map<String, Object> body)
            throws Exception {
        return mockMvc.perform(
                as(put(BASE), agency, role)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private static Map<String, Object> valid() {
        Map<String, Object> m = new HashMap<>();
        m.put("fromName", "Agence du Port");
        m.put("fromEmail", " Contact@Port-Test.INVALID ");
        m.put("replyTo", "agents@port-test.invalid");
        m.put("smtpHost", "smtp.port-test.invalid");
        m.put("smtpPort", 587);
        m.put("security", "starttls");
        m.put("username", "contact@port-test.invalid");
        m.put("password", SECRET);
        return m;
    }

    private Optional<EmailProviderConfig> row(String org) {
        entityManager.flush();
        entityManager.clear();
        return configs.findAll().stream().filter(c -> org.equals(c.getOrgId())).findFirst();
    }

    @Test
    void theAdminLinksTheAgencyServerAndThePasswordIsNeverShown() throws Exception {
        mockMvc.perform(as(get(BASE), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(false));

        save(A, "ADMIN", valid())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.fromEmail").value("contact@port-test.invalid"))
                .andExpect(jsonPath("$.security").value("STARTTLS"))
                .andExpect(jsonPath("$.passwordSet").value(true))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.smtpPasswordEncrypted").doesNotExist());

        EmailProviderConfig c = row(A).orElseThrow();
        assertThat(c.getEnabled()).isTrue();
        assertThat(c.getProviderType()).isEqualTo("SMTP");
        assertThat(c.getFromName()).isEqualTo("Agence du Port");
        assertThat(c.getReplyToEmail()).isEqualTo("agents@port-test.invalid");
        assertThat(c.getUseTls()).isTrue();
        assertThat(c.getUseSsl()).isFalse();
        assertThat(c.getSmtpPasswordEncrypted()).isEqualTo(SECRET);
        String stored =
                jdbc.queryForObject(
                        "SELECT smtp_password_encrypted FROM email_provider_config WHERE org_id = ?",
                        String.class,
                        A);
        assertThat(stored).isNotEqualTo(SECRET).doesNotContain(SECRET);

        mockMvc.perform(as(get(BASE), A, "ADMIN"))
                .andExpect(jsonPath("$.smtpHost").value("smtp.port-test.invalid"))
                .andExpect(jsonPath("$.passwordSet").value(true))
                .andExpect(
                        content()
                                .string(
                                        org.hamcrest.Matchers.not(
                                                org.hamcrest.Matchers.containsString(
                                                        "mot-de-passe"))));

        // Sans mot de passe : celui enregistré est gardé ; la même ligne est mise à jour.
        Map<String, Object> ssl = valid();
        ssl.put("password", null);
        ssl.put("security", "SSL");
        ssl.put("smtpPort", 465);
        save(A, "ADMIN", ssl).andExpect(status().isOk());
        c = row(A).orElseThrow();
        assertThat(c.getUseSsl()).isTrue();
        assertThat(c.getUseTls()).isFalse();
        assertThat(c.getSmtpPort()).isEqualTo(465);
        assertThat(c.getSmtpPasswordEncrypted()).isEqualTo(SECRET);
        assertThat(configs.findAll().stream().filter(x -> A.equals(x.getOrgId())).count())
                .isEqualTo(1);

        mockMvc.perform(as(delete(BASE), A, "ADMIN")).andExpect(status().isNoContent());
        assertThat(row(A)).isEmpty();
    }

    @Test
    void invalidSettingsAreRefusedAndNothingIsWritten() throws Exception {
        List<Map.Entry<String, Object>> bad =
                List.of(
                        Map.entry("fromEmail", "pas-une-adresse"),
                        Map.entry("fromEmail", "Agence <contact@port-test.invalid>"),
                        Map.entry("replyTo", "agents@"),
                        Map.entry("smtpHost", "smtp gmail com"),
                        Map.entry("smtpHost", "mail.localhost"),
                        Map.entry("smtpPort", 6379),
                        Map.entry("security", "NONE"),
                        Map.entry("username", " "),
                        Map.entry("password", ""));
        for (Map.Entry<String, Object> e : bad) {
            Map<String, Object> body = valid();
            body.put(e.getKey(), e.getValue());
            save(A, "ADMIN", body).andExpect(status().isBadRequest());
        }
        Map<String, Object> missing = valid();
        missing.remove("fromEmail");
        save(A, "ADMIN", missing).andExpect(status().isBadRequest());
        assertThat(row(A)).isEmpty();
    }

    @Test
    void onlyTheAdminOfTheAgencyReachesItsSender() throws Exception {
        save(A, "ADMIN", valid()).andExpect(status().isOk());

        for (String role : List.of("MANAGER", "AGENT", "OWNER")) {
            mockMvc.perform(as(get(BASE), A, role)).andExpect(status().isForbidden());
            save(A, role, valid()).andExpect(status().isForbidden());
            mockMvc.perform(as(delete(BASE), A, role)).andExpect(status().isForbidden());
            mockMvc.perform(as(post(BASE + "/test"), A, role)).andExpect(status().isForbidden());
        }

        // Une autre agence ne voit ni ne retire l'expéditeur de A.
        mockMvc.perform(as(get(BASE), B, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(false));
        mockMvc.perform(as(delete(BASE), B, "ADMIN")).andExpect(status().isNoContent());
        mockMvc.perform(as(post(BASE + "/test"), B, "ADMIN")).andExpect(status().isConflict());
        assertThat(row(A)).isPresent();
        verify(tester, never()).send(any(), any());
    }

    @Test
    void theTestGoesToTheAdminAndReportsTheServerAnswer() throws Exception {
        save(A, "ADMIN", valid()).andExpect(status().isOk());
        when(tester.send(any(), eq("admin@port-test.invalid"))).thenReturn(Optional.empty());

        mockMvc.perform(
                        post(BASE + "/test")
                                .header(TENANT_HEADER, A)
                                .with(
                                        jwt().jwt(
                                                        j ->
                                                                j.claim("sub", "admin-a")
                                                                        .claim("org_id", A)
                                                                        .claim(
                                                                                "email",
                                                                                "admin@port-test.invalid"))
                                                .authorities(
                                                        new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sent").value(true))
                .andExpect(jsonPath("$.to").value("admin@port-test.invalid"));

        // Sans adresse dans le jeton : l'essai part vers l'adresse d'expédition.
        when(tester.send(any(), eq("contact@port-test.invalid")))
                .thenReturn(Optional.of("le serveur a refusé l'identifiant ou le mot de passe."));
        mockMvc.perform(as(post(BASE + "/test"), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sent").value(false))
                .andExpect(jsonPath("$.to").value("contact@port-test.invalid"))
                .andExpect(
                        jsonPath("$.message")
                                .value(org.hamcrest.Matchers.containsString("refusé")));
    }

    @Test
    void aReadOnlyAgencyReadsButDoesNotChangeItsSender() throws Exception {
        agencies.readOnly("ORG-SENDER-RO");
        mockMvc.perform(as(get(BASE), "ORG-SENDER-RO", "ADMIN")).andExpect(status().isOk());
        save("ORG-SENDER-RO", "ADMIN", valid())
                .andExpect(status().isPaymentRequired())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.startsWith("SUBSCRIPTION_READ_ONLY")));
        assertThat(row("ORG-SENDER-RO")).isEmpty();
    }
}
