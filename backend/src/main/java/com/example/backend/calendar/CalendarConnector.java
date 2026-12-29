package com.example.backend.calendar;

import com.example.backend.integrations.connections.IntegrationAuthException;
import com.example.backend.integrations.connections.IntegrationConnector;
import com.example.backend.integrations.connections.IntegrationProduct;
import com.example.backend.integrations.connections.IntegrationProvider;
import com.example.backend.integrations.connections.IntegrationTransientException;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/**
 * Google Agenda ou Outlook vu par le socle des intégrations : connexion OAuth et jetons, les
 * erreurs du fournisseur traduites en refus définitif ou en panne passagère. Les événements et les
 * plages occupées restent dans {@link CalendarSyncService}.
 */
public class CalendarConnector implements IntegrationConnector {

    private final CalendarProvider provider;
    private final IntegrationProvider id;
    private final List<String> scopes;

    public CalendarConnector(CalendarProvider provider, String scopes) {
        this.provider = provider;
        this.id = IntegrationProvider.valueOf(provider.id());
        this.scopes = Arrays.stream(scopes.trim().split("\\s+")).toList();
    }

    public CalendarProvider calendar() {
        return provider;
    }

    @Override
    public IntegrationProvider provider() {
        return id;
    }

    @Override
    public IntegrationProduct product() {
        return IntegrationProduct.CALENDAR;
    }

    @Override
    public boolean configured() {
        return provider.configured();
    }

    @Override
    public List<String> requiredScopes() {
        return scopes;
    }

    @Override
    public String authorizationUrl(String state, String redirectUri) {
        return provider.authorizationUrl(state, redirectUri);
    }

    @Override
    public Tokens exchange(String code, String redirectUri) {
        return tokens(translated(() -> provider.exchange(code, redirectUri)));
    }

    @Override
    public Tokens refresh(String refreshToken) {
        return tokens(translated(() -> provider.refresh(refreshToken)));
    }

    @Override
    public Account account(String accessToken) {
        String email = translated(() -> provider.accountEmail(accessToken));
        return new Account(email, email);
    }

    /** Les fournisseurs ne disent pas toujours les autorisations accordées : vide = inconnu. */
    private static Tokens tokens(CalendarProvider.Tokens t) {
        return new Tokens(t.accessToken(), t.refreshToken(), t.expiresInSeconds(), "");
    }

    /** Erreurs du fournisseur → erreurs du socle (à reconnecter, ou à réessayer plus tard). */
    static <T> T translated(Supplier<T> call) {
        try {
            return call.get();
        } catch (CalendarProvider.AuthException e) {
            throw new IntegrationAuthException(e.getMessage());
        } catch (CalendarProvider.ProviderException e) {
            if ("RATE_LIMITED".equals(e.getMessage())) {
                throw new IntegrationTransientException(
                        "HTTP_429", "Limite de débit du fournisseur.", e.retryAfter());
            }
            throw new IntegrationTransientException("PROVIDER_ERROR", e.getMessage());
        } catch (java.time.DateTimeException e) {
            throw new IntegrationTransientException(
                    "UNEXPECTED_RESPONSE", "Réponse inattendue du fournisseur.");
        }
    }
}
