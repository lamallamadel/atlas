# Référence de l'API

- Type : architecture (référence)
- Statut : en vigueur ; remplace `03_technique/03_api_contracts.md`, `12_api_pro_crm_b2b_demo.md`, `13_api_pro_listings.md` et `15_api_public_portal_biz.md` (archivés : ils décrivaient des chemins `/api/public/v1` et des paquets `com.atlasia` jamais construits)
- Source de vérité : le code, décrit par OpenAPI (springdoc)
- Dernière vérification : 2026-12-14

## Où lire le contrat

Le contrat détaillé (paramètres, corps, réponses, codes d'erreur) n'est plus écrit à la main : il est
**généré par le backend** à partir du code.

| Quoi | Adresse (backend local : `http://localhost:8080`) |
|---|---|
| Description OpenAPI (JSON) | `/v3/api-docs` |
| Interface de lecture et d'essai | `/swagger-ui.html` |

Pour garder une copie datée, par exemple avant une livraison :

```bash
curl -s http://localhost:8080/v3/api-docs > openapi-$(date +%F).json
```

La liste des contrôleurs, avec leur chemin de base, le nombre de points d'accès, les rôles exigés et
le module requis, est générée depuis le code : **[index des contrôleurs](09b_index_api.md)**
(123 contrôleurs, environ 710 points d'accès au 2026-12-14). Pour la mettre à jour :

```bash
python3 scripts/docs/generer_index_api.py > docs/atlas-immobilier/03_architecture/09b_index_api.md
```

## Familles d'API

| Famille | Chemins | Appelant | Authentification |
|---|---|---|---|
| Espace Pro | `/api/v1/**` | Frontend, membres d'agence | Jeton JWT + en-tête `X-Org-Id` |
| Espace propriétaire | `/api/v1/owner/**` | Frontend, propriétaires | Jeton JWT, rôle `OWNER` |
| Administration | `/api/v1/admin/**` | Équipe Atlas | Jeton JWT, `SUPER_ADMIN` (`MODERATOR` pour les vérifications et la modération) |
| Portail et vitrine | `/api/v1/portal/**`, `/api/v1/public/consent/**` | Public | Aucune ; limites par IP |
| API publique | `/api/public/v1/**` | Outils des agences, Mubawab, Avito | Clé d'API `X-API-Key` ; dossiers et webhooks soumis au module `addon.public_api`, coupé par défaut |
| Webhooks entrants | `/api/v1/webhooks/**` | Meta, Twilio, Stripe, DocuSign | Signature du prestataire |

Détail des règles d'accès : [sécurité et cloisonnement](08_securite_multi_agence.md).

## Conventions

- **Erreurs** : réponses `application/problem+json` (RFC 9457) avec un `detail` en français ; les
  refus de droits portent un code (`ORG_CLAIM_MISSING`, `FEATURE_DISABLED`…).
- **Pagination** : paramètres Spring `page`, `size`, `sort` ; réponse `Page` (`content`, `totalElements`…).
- **Versions** : `/api/v1` pour l'application ; `/api/public/v1` pour l'API publique, qui ne change
  pas sans nouvelle version.
- **Dates** : ISO 8601 ; heure du Maroc pour l'affichage.

## Points ouverts

- `/swagger-ui.html` et `/v3/api-docs` sont ouverts à tous en production (`SPRINGDOC_ENABLED`, vrai par
  défaut). Avec un dépôt rendu privé, faut-il aussi les fermer en production ? (à décider)
- Un contrat publié pour les intégrateurs (API publique) ne sera utile que lorsque le module sera
  ouvert à des agences.
