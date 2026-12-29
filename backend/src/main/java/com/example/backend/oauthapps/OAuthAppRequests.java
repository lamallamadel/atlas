package com.example.backend.oauthapps;

import com.example.backend.mandate.AgencyAlert;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Un membre a voulu autoriser une application que l'administrateur ne lui permet pas (SF-28, § 10,
 * EX-OAU-009) : les administrateurs le savent, une fois par application, par membre et par jour au
 * plus. Le « déjà prévenu » est gardé en mémoire, comme pour {@code ApiKeyLimitAlerts}.
 */
@Component
public class OAuthAppRequests {

    static final String PATH = "/pro/parametres/applications";

    private final ApplicationEventPublisher events;
    private final Map<String, LocalDate> sent = new ConcurrentHashMap<>();
    private Clock clock = Clock.systemDefaultZone();

    public OAuthAppRequests(ApplicationEventPublisher events) {
        this.events = events;
    }

    @Autowired(required = false)
    void setClock(Clock clock) {
        this.clock = clock;
    }

    /** Vrai si les administrateurs ont été prévenus par cet appel. */
    public boolean requested(OAuthApp app, String subject, String memberName) {
        LocalDate today = LocalDate.now(clock);
        if (today.equals(sent.put(app.getId() + "|" + subject, today))) {
            return false;
        }
        String who = memberName == null || memberName.isBlank() ? "Un membre" : memberName.strip();
        events.publishEvent(
                AgencyAlert.forRoles(
                        app.getOrgId(),
                        Set.of("ADMIN"),
                        "Demande d'accès pour « " + app.getName() + " »",
                        who
                                + " a voulu autoriser l'application « "
                                + app.getName()
                                + " », que les membres ne peuvent pas encore utiliser. Vous pouvez"
                                + " la leur permettre dans Paramètres, Applications.",
                        PATH));
        return true;
    }

    /** Pour les tests : oublie les demandes déjà transmises. */
    void reset() {
        sent.clear();
    }
}
