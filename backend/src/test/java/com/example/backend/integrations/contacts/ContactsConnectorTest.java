package com.example.backend.integrations.contacts;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Lecture des carnets Google et Outlook, sans réseau (SF-18). */
class ContactsConnectorTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static GoogleContactsConnector google(boolean enabled, String id) {
        return new GoogleContactsConnector(enabled, id, id, "a", "t", "api", "u");
    }

    @Test
    void offeredOnlyWhenSwitchedOnAndConfigured() {
        assertThat(google(false, "client").configured()).isFalse();
        assertThat(google(true, "").configured()).isFalse();
        assertThat(google(true, "client").configured()).isTrue();
        assertThat(new MicrosoftContactsConnector(false, "c", "s", "common", "l", "g").configured())
                .isFalse();
        // Lecture seule (EX-CTC-001).
        assertThat(GoogleContactsConnector.SCOPES).contains("contacts.readonly");
        assertThat(MicrosoftContactsConnector.SCOPES)
                .contains("Contacts.Read")
                .doesNotContain("Write");
    }

    @Test
    void googlePersonKeepsNamePhonesEmailsAndLabels() throws Exception {
        var p =
                GoogleContactsConnector.person(
                        JSON.readTree(
                                """
                                {"resourceName":"people/c9","names":[{"displayName":"Salma Idrissi",
                                "givenName":"Salma","familyName":"Idrissi"}],
                                "phoneNumbers":[{"value":"06 61 11 22 33","canonicalForm":"+212661112233"}],
                                "emailAddresses":[{"value":" Salma@Exemple.ma "}],
                                "memberships":[{"contactGroupMembership":{"contactGroupResourceName":"contactGroups/x"}}],
                                "metadata":{"sources":[{"updateTime":"2026-12-01T10:00:00Z"}]}}
                                """));
        assertThat(p.id()).isEqualTo("people/c9");
        assertThat(p.firstName()).isEqualTo("Salma");
        assertThat(p.phones()).containsExactly("+212661112233");
        assertThat(p.groups()).containsExactly("contactGroups/x");
        assertThat(p.updatedAt()).isNotNull();
        assertThat(ContactValues.email(p)).isEqualTo("salma@exemple.ma");
        assertThat(ContactValues.phone(p)).isEqualTo("+212661112233");
    }

    @Test
    void outlookContactAndPagesOnlyAtGraph() throws Exception {
        var c =
                MicrosoftContactsConnector.person(
                        JSON.readTree(
                                """
                                {"id":"AAM1","displayName":"","givenName":"Hind","surname":"Lahlou",
                                "mobilePhone":"0671000000","businessPhones":["0522000000"],
                                "emailAddresses":[{"address":"hind@exemple.ma"}]}
                                """),
                        "folder-1");
        assertThat(ContactValues.name(c)).isEqualTo("Hind Lahlou");
        assertThat(c.phones()).containsExactly("0671000000", "0522000000");
        assertThat(ContactValues.phone(c)).isEqualTo("+212671000000");
        assertThat(c.groups()).isEqualTo(Set.of("folder-1"));
        String graph = "https://graph.microsoft.com/v1.0";
        assertThat(
                        MicrosoftContactsConnector.nextLink(
                                JSON.readTree(
                                        "{\"@odata.nextLink\":\""
                                                + graph
                                                + "/me/contacts?skip=2\"}"),
                                graph))
                .isNotNull();
        // Une page suivante ailleurs n'est jamais suivie : le jeton n'y part pas.
        assertThat(
                        MicrosoftContactsConnector.nextLink(
                                JSON.readTree("{\"@odata.nextLink\":\"https://evil.test/x\"}"),
                                graph))
                .isNull();
    }

    @Test
    void withoutPhoneNorEmailThereIsNothingToImport() {
        var p =
                new ContactsConnector.Person(
                        "x",
                        "Maman",
                        null,
                        null,
                        List.of(),
                        List.of("pas-un-email"),
                        Set.of(),
                        null);
        assertThat(ContactValues.hasDetails(p)).isFalse();
        assertThat(ContactValues.name(p)).isEqualTo("Maman");
    }
}
