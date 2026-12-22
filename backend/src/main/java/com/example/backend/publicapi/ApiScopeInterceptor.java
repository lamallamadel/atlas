package com.example.backend.publicapi;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/** Applique {@link RequiresApiScope} aux routes de l'API publique, avant le contrôleur. */
@Component
public class ApiScopeInterceptor implements HandlerInterceptor {

    /** Attribut posé par {@code ApiKeyAuthenticationFilter} : portées de la clé appelante. */
    public static final String SCOPES_ATTRIBUTE = "apiScopes";

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        // Jeton d'application (SF-28) : la route doit déclarer sa portée, et le jeton la porter.
        Object oauthScopes =
                request.getAttribute(com.example.backend.oauthapps.OAuthCaller.SCOPES_ATTRIBUTE);
        if (oauthScopes instanceof Set<?> appScopes) {
            com.example.backend.oauthapps.RequiresOAuthScope needed =
                    AnnotatedElementUtils.findMergedAnnotation(
                            method.getMethod(),
                            com.example.backend.oauthapps.RequiresOAuthScope.class);
            if (needed != null && appScopes.contains(needed.value())) {
                return true;
            }
            refuse(
                    response,
                    "OAUTH_SCOPE_REQUIRED",
                    needed == null
                            ? "Cette route n'est pas ouverte aux applications."
                            : "Cette application n'a pas l'accès « "
                                    + needed.value().value()
                                    + " » : demandez-le à l'utilisateur.");
            return false;
        }
        RequiresApiScope required = required(method);
        if (required == null) {
            return true;
        }
        Object granted = request.getAttribute(SCOPES_ATTRIBUTE);
        if (granted instanceof Set<?> scopes && scopes.contains(required.value())) {
            return true;
        }
        refuse(
                response,
                "API_SCOPE_REQUIRED",
                "Cette clé est en lecture seule : donnez-lui la portée écriture dans Paramètres →"
                        + " Accès API.");
        return false;
    }

    private static void refuse(HttpServletResponse response, String code, String message)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter()
                .write("{\"error\":\"" + code + "\",\"message\":\"" + message + "\"}");
    }

    static RequiresApiScope required(HandlerMethod method) {
        RequiresApiScope onMethod =
                AnnotatedElementUtils.findMergedAnnotation(
                        method.getMethod(), RequiresApiScope.class);
        return onMethod != null
                ? onMethod
                : AnnotatedElementUtils.findMergedAnnotation(
                        method.getBeanType(), RequiresApiScope.class);
    }
}
