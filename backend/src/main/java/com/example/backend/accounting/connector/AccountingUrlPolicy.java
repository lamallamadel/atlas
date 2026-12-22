package com.example.backend.accounting.connector;

import com.example.backend.service.WebhookTargets;
import java.net.URI;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Adresses de logiciel comptable acceptées : https seulement, jamais le réseau interne d'Atlas
 * (contrôle repris avant chaque appel, au cas où le nom changerait d'adresse). Les tests et les
 * parcours parlent à un faux Odoo local : {@code atlas.accounting.allow-local-urls} le permet, et
 * n'est jamais posé en production.
 */
@Component
public class AccountingUrlPolicy {

    private volatile boolean allowLocal;

    public AccountingUrlPolicy(
            @Value("${atlas.accounting.allow-local-urls:false}") boolean allowLocal) {
        this.allowLocal = allowLocal;
    }

    /** Pour les tests : permettre (ou non) un faux logiciel sur la machine. */
    public void setAllowLocal(boolean allowLocal) {
        this.allowLocal = allowLocal;
    }

    /** Adresse normalisée (sans barre finale) ; {@link AccountingRejection} si elle est refusée. */
    public String check(String url) {
        String raw = url == null ? "" : url.trim();
        while (raw.endsWith("/")) {
            raw = raw.substring(0, raw.length() - 1);
        }
        URI uri;
        try {
            uri = URI.create(raw);
        } catch (IllegalArgumentException e) {
            throw refused("adresse illisible");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (uri.getHost() == null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw refused("adresse attendue de la forme https://monagence.odoo.com");
        }
        if (allowLocal) {
            if (!scheme.equals("https") && !scheme.equals("http")) {
                throw refused("seuls http et https sont permis");
            }
            return raw;
        }
        if (!scheme.equals("https")) {
            throw refused("seule une adresse en https est acceptée");
        }
        WebhookTargets.refusal(raw, true)
                .ifPresent(
                        reason -> {
                            throw refused(reason);
                        });
        return raw;
    }

    private static AccountingRejection refused(String reason) {
        return new AccountingRejection(
                "ACCOUNTING_URL_REFUSED", "Adresse du logiciel refusée : " + reason + ".");
    }
}
