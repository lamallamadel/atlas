package com.example.backend.integrations.contacts;

import com.example.backend.integrations.connections.IntegrationConnector;
import com.example.backend.integrations.connections.IntegrationProduct;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Carnet d'adresses Google ou Outlook d'un membre, en lecture seule (SF-18, EX-CTC-001). La
 * connexion et les jetons sont ceux du socle (SF-15) ; le carnet est lu en entier à chaque fois et
 * rien n'en est gardé sans le choix du membre (R-CTC-01).
 */
public interface ContactsConnector extends IntegrationConnector {

    /** Au plus ce nombre de contacts lus dans un carnet ; le reste n'est pas proposé. */
    int MAX_PEOPLE = 10_000;

    /** Groupe : étiquette Google, dossier de contacts Outlook. */
    record Group(String id, String name) {}

    /**
     * Contact du carnet. {@code phones} et {@code emails} dans l'ordre de l'éditeur ; {@code
     * updatedAt} nul quand l'éditeur ne le dit pas.
     */
    record Person(
            String id,
            String name,
            String firstName,
            String lastName,
            List<String> phones,
            List<String> emails,
            Set<String> groups,
            Instant updatedAt) {}

    /** {@code truncated} : le carnet dépasse {@link #MAX_PEOPLE}. */
    record Book(List<Group> groups, List<Person> people, boolean truncated) {}

    @Override
    default IntegrationProduct product() {
        return IntegrationProduct.CONTACTS;
    }

    Book book(String accessToken);
}
