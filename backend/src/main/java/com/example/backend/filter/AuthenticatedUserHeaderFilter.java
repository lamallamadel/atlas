package com.example.backend.filter;

import com.example.backend.util.CurrentUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Optional;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * L'en-tête {@code X-User-Id} n'est jamais cru tel qu'envoyé : pour une requête authentifiée, il
 * est remplacé par l'identifiant du jeton. Des contrôleurs (commentaires, approbations de
 * documents, signature électronique) lisaient cet en-tête comme identité : n'importe qui pouvait
 * approuver à la place de l'approbateur désigné en l'envoyant. S'exécute après la chaîne de
 * sécurité (ordre le plus bas), quand l'utilisateur est connu.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class AuthenticatedUserHeaderFilter extends OncePerRequestFilter {

    static final String HEADER = "X-User-Id";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            jakarta.servlet.http.HttpServletResponse response,
            FilterChain chain)
            throws ServletException, IOException {
        Optional<String> user = CurrentUser.id();
        if (user.isEmpty()) {
            // Pas d'utilisateur authentifié : l'en-tête n'est pas une identité, on le retire.
            chain.doFilter(
                    request.getHeader(HEADER) == null ? request : withHeader(request, null),
                    response);
            return;
        }
        chain.doFilter(withHeader(request, user.get()), response);
    }

    private static HttpServletRequest withHeader(HttpServletRequest request, String value) {
        return new HttpServletRequestWrapper(request) {
            @Override
            public String getHeader(String name) {
                return HEADER.equalsIgnoreCase(name) ? value : super.getHeader(name);
            }

            @Override
            public Enumeration<String> getHeaders(String name) {
                if (!HEADER.equalsIgnoreCase(name)) {
                    return super.getHeaders(name);
                }
                return value == null
                        ? Collections.emptyEnumeration()
                        : Collections.enumeration(java.util.List.of(value));
            }

            @Override
            public Enumeration<String> getHeaderNames() {
                java.util.List<String> names = Collections.list(super.getHeaderNames());
                names.removeIf(HEADER::equalsIgnoreCase);
                if (value != null) {
                    names.add(HEADER);
                }
                return Collections.enumeration(names);
            }
        };
    }
}
