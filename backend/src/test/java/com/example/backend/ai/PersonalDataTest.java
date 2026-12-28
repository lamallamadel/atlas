package com.example.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class PersonalDataTest {

    @Test
    void contactDetailsAndIdentityNumbersAreMasked() {
        assertThat(
                        PersonalData.masked(
                                "karim.alami+immo@mail.co.ma, 06 12 34 56 78, titre foncier n° 12345/67,"
                                        + " TF : 9876/C, CIN AB123456"))
                .isEqualTo(
                        "[e-mail masqué], [téléphone masqué], [titre foncier masqué],"
                                + " [titre foncier masqué], CIN [CIN masqué]");
        String longName = "a".repeat(90);
        assertThat(PersonalData.masked("écrire à " + longName + "@mail.ma"))
                .isEqualTo("écrire à [e-mail masqué]");
    }

    @Test
    void aHostileTextIsReadQuickly() {
        String text =
                "%".repeat(200_000)
                        + " tf"
                        + "\t".repeat(200_000)
                        + " tf n"
                        + " ".repeat(200_000)
                        + "a@"
                        + ".".repeat(200_000);
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> PersonalData.masked(text));
    }
}
