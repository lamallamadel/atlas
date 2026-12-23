# Connexion MCP : essai de Keycloak 24.0.5

Essai du 2026-12-23 sur un Keycloak 24.0.5 local et jetable (Java 21). Client public, PKCE S256, consentement demandé, sans compte de service (SF-29, R-MCP-03).

| Point | Résultat |
|---|---|
| Client public sans secret, retour `https://claude.ai/api/mcp/auth_callback` | Oui |
| Paramètre `resource` à l'autorisation et au jeton | Ignoré sans erreur |
| `aud` = adresse du serveur MCP (`oidc-audience-mapper`) | Oui, y compris après renouvellement |
| Écran de consentement avec les portées | Oui (« Lire les dossiers », « Offline Access ») |
| `offline_access`, rotation du jeton de renouvellement | Oui ; l'ancien rejoué est refusé (`invalid_grant`) et coupe aussi le nouveau |
| Retour local sur n'importe quel port | Oui avec `http://localhost/callback` et `http://127.0.0.1/callback` **sans port** ; avec un port écrit, seul ce port passe |
| Adresse de retour étrangère | Refusée (400) |
| Sans PKCE, ou PKCE `plain` | Refusé |
| `authorization_response_iss_parameter_supported` | `true`, et `iss` présent au retour : ChatGPT devrait utiliser son adresse fixe `https://chatgpt.com/connector_platform_oauth_redirect` |
| `token_endpoint_auth_methods_supported` | Ne cite pas `none`, bien que le client public fonctionne : risque à vérifier avec ChatGPT |
| Métadonnées | Seulement `/realms/<realm>/.well-known/openid-configuration` ; les formes `oauth-authorization-server` répondent 404 |

Keycloak 24.0.5 ne démarre pas sur Java 25 (`getSubject is not supported`).

## Reste à essayer avec de vrais comptes

Claude, Claude Code et ChatGPT, sur un serveur accessible par Internet : identifiant client seul, version de protocole envoyée, adresse de retour. Fait à la recette (tâche 9 du plan) ; seul le cas de ChatGPT peut encore changer la conception.
