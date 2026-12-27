package com.example.backend.security;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/**
 * Ce que le comptable d'une agence peut ouvrir (SF-25 § 7, D-CPT-12). Il n'est pas membre de
 * terrain : ni dossiers, ni annonces, ni clients, ni équipe. Hors de cette liste, toute route
 * {@code /api/**} lui répond 403, même celles qui ne demandent qu'une connexion : c'est la liste
 * qui ouvre, pas l'absence de {@code @PreAuthorize}.
 *
 * <p>Un compte qui a aussi un rôle d'agence (admin, manager, agent) ou de plateforme n'est pas
 * concerné : son autre rôle décide.
 */
public final class AccountantScope {

    /**
     * Son compte, ses préférences, les modules et l'état de l'abonnement de l'agence. Pas les
     * notifications : leur liste est celle de toute l'agence (dossiers, clients), pas celle du
     * destinataire.
     */
    private static final List<String> SHELL =
            List.of(
                    "/api/v1/me",
                    "/api/v1/user/preferences",
                    "/api/v1/features",
                    "/api/v1/ping",
                    // Les siennes seulement (NotificationService), en lecture.
                    "/api/v1/notifications",
                    "/api/v1/billing/status");

    /** La comptabilité de l'agence (SF-25 § 8). */
    private static final List<String> ACCOUNTING =
            List.of("/api/v1/accounting", "/api/v1/fee-requests", "/api/v1/fee-payments");

    /** Demandes de facture d'un dossier : la seule route sous un dossier. */
    private static final Pattern DOSSIER_FEE_REQUESTS =
            Pattern.compile("^/api/v1/dossiers/[^/]+/fee-requests(/.*)?$");

    private static final Set<String> OTHER_ROLES =
            Set.of(
                    "ROLE_ADMIN",
                    "ROLE_MANAGER",
                    "ROLE_AGENT",
                    "ROLE_PRO",
                    "ROLE_SUPER_ADMIN",
                    "ROLE_MODERATOR",
                    "ROLE_OWNER");

    private AccountantScope() {}

    /** Comptable sans autre rôle d'agence ni de plateforme. */
    public static boolean isAccountantOnly(Authentication authentication) {
        if (authentication == null) {
            return false;
        }
        boolean accountant = false;
        for (GrantedAuthority a : authentication.getAuthorities()) {
            String name = a.getAuthority();
            if (OTHER_ROLES.contains(name)) {
                return false;
            }
            accountant |= "ROLE_ACCOUNTANT".equals(name);
        }
        return accountant;
    }

    /** Chemin (sans le contexte de l'application) ouvert au comptable. */
    public static boolean allows(String path) {
        if (path == null) {
            return false;
        }
        return startsWithAny(path, SHELL)
                || startsWithAny(path, ACCOUNTING)
                || DOSSIER_FEE_REQUESTS.matcher(path).matches();
    }

    private static boolean startsWithAny(String path, List<String> prefixes) {
        for (String prefix : prefixes) {
            if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                return true;
            }
        }
        return false;
    }
}
