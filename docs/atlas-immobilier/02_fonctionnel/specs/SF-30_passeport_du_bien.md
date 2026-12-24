# SF-30 Passeport du bien : des preuves datées à la place d'un badge « vérifié », pour comparer deux biens

> **Type** : TO-BE  
> **Statut** : Brouillon, rien de codé. Rédigé le 2026-12-24 à la demande d'Adel ; ses douze décisions du même soir sont au § 14. Construit après le lancement, de mi-juin à mi-juillet 2027, montré d'abord aux seules agences pendant 14 jours, puis mis en service pour toutes les agences en même temps, sans pilote. Jusque-là, les badges actuels restent visibles.  
> **Source de vérité** : Oui (preuves par annonce, confirmation de disponibilité, comparateur, liste « À vérifier »)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-24, sur `master` au commit `3722a1f`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-01_portail_public.md` (fiche, page `/verifie/<id>`)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-05_publication_annonces.md` (statuts des annonces)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md` et `SF-07_mandat_signature.md` (mandat, bourse, espace propriétaire)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-12_api_publique_portail_client.md` (espace client)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-16_agenda.md` (rendez-vous)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-26_console_plateforme.md` (réglages de la plateforme)
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-27_amelioration_ia.md` (grille de preuves de l'IA, statut « Absent »)
- Calendrier détaillé, effort et risques de la mise en service : document de pilotage, hors dépôt

## 1. En bref

Aujourd'hui, le portail affiche « Bien vérifié » (un numéro de titre foncier trouvé par l'équipe) et « Annonce vérifiée » (une agence contrôlée), et la vitrine vend un « Badge Pro Vérifié ». Ces badges promettent plus qu'ils ne contrôlent. Le passeport les remplace par une liste de preuves datées : pour chaque information, qui l'a fournie, quand, et ce que cela couvre. Une preuve trop ancienne passe à « À reconfirmer », jamais à « vendu ». L'acheteur compare deux biens et voit ce qui reste à demander. Atlas ne vend aucun statut « vérifié » : la fonction est dans les trois offres (Essentiel, Agence, Réseau).

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent et manager | `PRO`, `MANAGER` | Confirment la disponibilité de leurs annonces, cochent ce qu'ils ont vu en visite, voient ce qui est à reconfirmer |
| Administrateur d'agence | `ADMIN` | Idem, et voit l'historique de toutes les annonces de l'agence |
| Propriétaire inscrit (bourse aux mandats) ou particulier qui publie | `OWNER` | Confirme lui-même que son bien est toujours en vente ; demande le contrôle du numéro de titre foncier |
| Acheteur ou locataire | visiteur, ou client avec lien d'espace client | Lit le passeport, compare deux biens, lit la liste « À vérifier » |
| Équipe Atlas | `SUPER_ADMIN`, modérateur | Contrôle l'agence (registre de commerce, ICE) et le numéro de titre foncier déclaré, règle les durées de validité, met le passeport en service |

## 3. Périmètre

**Inclus :** preuves par annonce publiée (annonceur, mandat, disponibilité, prix, surface, charges, visites avec ce que l'agence a vu, titre foncier) ; confirmation de disponibilité en un geste par l'agence, par le propriétaire inscrit ou par le particulier ; expiration et rappels ; section « Passeport du bien » sur la fiche du portail ; page publique `/verifie/<id>` refaite en passeport, à la même adresse pour que les liens déjà diffusés marchent ; comparateur de deux biens sur le portail et dans l'espace client ; liste « À vérifier avant de vous engager » ; encadré des limites ; remplacement des badges « vérifié » et du mot « vérifié » sur la vitrine et la page agence ; contrôle du numéro de titre foncier gardé, avec un texte qui dit ce qu'il prouve et ce qu'il ne prouve pas.

**Exclu :** contre-visite par un intervenant envoyé par Atlas (Atlas n'a pas ce service) ; examen du certificat de propriété ou de tout autre document officiel (seule l'existence du numéro de titre est contrôlée) ; justificatif de charges ; affichage d'un numéro de titre, d'une adresse précise ou d'un nom de propriétaire ; expertise technique ; preuves sur Mubawab et Avito, qui n'affichent que le lien vers la page publique.

### Ce que le code a déjà (au commit `3722a1f`)

| Preuve | Ce que le code a | Où | Sans saisie en plus |
|---|---|---|---|
| Annonceur | Agence contrôlée à la main (registre de commerce, ICE) ; pièce d'identité du particulier contrôlée, non conservée. Pas de date de contrôle. | `AgencyVerificationService`, `VerificationService.setOwnerVerified`, `organization.verified` | Oui, en ajoutant la date |
| Mandat | Type, signature, fin, statut. Signature déclarée par l'agence (`markSigned`) après acceptation par code du propriétaire, ou signée en ligne (SF-07). Seulement pour les biens de la bourse. | `MandateEntity`, `MandateLifecycleService`, `annonce.mandate_id` | Oui, pour la bourse |
| Disponibilité | Rien : une annonce reste `PUBLISHED` sans date de confirmation. | `Annonce` | Non, geste nouveau |
| Prix, surface | Valeurs de l'annonce, sans date propre. | `annonce.price`, `annonce.surface` | Oui, comme valeurs déclarées |
| Charges | Montant mensuel facultatif et « charges comprises ». | `annonce.rules_json` (`monthlyCharges`, `chargesIncluded`) | Oui |
| Visites | Rendez-vous `COMPLETED` d'un dossier lié à l'annonce ; notes libres et privées. | `AppointmentEntity`, `dossier.annonce_id` | Oui pour la date et le nombre ; non pour ce qui a été vu |
| Titre foncier | Numéro déclaré, cherché à la Conservation foncière par l'équipe, badge « Bien vérifié ». | `property.land_title_number`, `VerificationService.decideProperty` | Oui, en ajoutant la date |

Badges remplacés : « Bien vérifié » (`annonce-detail.component.html`, `owner-property.component.ts`, bourse), « Annonce vérifiée » et mention « ✓ Vérifié Atlas » dans les flux (`ListingVerificationService.badge`), « Badge Pro Vérifié » (vitrine, `shared/fonctions.ts`, `vitrine-home`, `agences`), « Agence vérifiée » (`agency-page.component.ts`).

## 4. Exigences et parcours

### Statuts

| Statut | Sens affiché à l'acheteur |
|---|---|
| Confirmé | Un acteur identifié (l'agence, le propriétaire, l'équipe Atlas) a confirmé cette information à cette date. |
| Déclaré | Une source a fourni cette information, sans contrôle indépendant. |
| Observé | L'agence a relevé cet élément lors d'une visite. Le statut ne couvre pas ce qui n'a pas été vu. |
| Expiré | La confirmation est trop ancienne. À reconfirmer, ce qui ne veut pas dire que le bien est vendu. |
| Non documenté | Aucune preuve fournie. Cette absence ne confirme ni n'infirme l'information. |

Il n'existe pas de statut « Vérifié », ni de note globale du bien.

### Types de preuves

| Preuve | Source possible | Statuts | Date affichée | Validité |
|---|---|---|---|---|
| Annonceur | Équipe Atlas | Confirmé, Non documenté | Contrôle de l'agence ou de la pièce d'identité | 12 mois (proposée) |
| Mandat | Signature en ligne des deux parties, ou agence (signature papier déclarée après acceptation par code du propriétaire) | Confirmé, Déclaré, Expiré, Non documenté | Signature | Jusqu'à la fin du mandat |
| Disponibilité | Agence, propriétaire inscrit ou particulier | Confirmé, Expiré, Non documenté | Dernière confirmation | 14 jours (décidée) |
| Prix | Agence ou particulier | Déclaré | Dernière modification du prix | Sans expiration |
| Surface | Agence ou particulier | Déclaré, Non documenté | Dernière modification | Sans expiration |
| Charges de copropriété | Agence ou particulier | Déclaré, Non documenté | Dernière modification | Sans expiration |
| Visites | Agence (rendez-vous terminé) | Observé, Expiré, Non documenté | Dernière visite, nombre de visites, cases cochées | 90 jours (proposée) |
| Titre foncier | Équipe Atlas | Confirmé (numéro trouvé), Déclaré (contrôle en attente), Non examiné | Contrôle | 12 mois (décidée) |

Règles d'affichage :
- La source s'affiche par son rôle et, pour une agence, par son nom commercial. Jamais le nom d'un agent, d'un propriétaire ou d'un client.
- Une confirmation du propriétaire et une de l'agence : la plus récente est affichée, l'autre reste dans l'historique.
- Visites : « Visite réalisée par l'agence le 16 novembre 2026 (3 visites en 90 jours) », puis « Vu par l'agence : logement, parties communes » pour les seules cases cochées.
- Titre foncier contrôlé : « Numéro de titre trouvé à la Conservation foncière par l'équipe Atlas Immobilier le 3 décembre 2026. Ce contrôle dit que le titre existe. Il ne dit pas qui est propriétaire aujourd'hui, ni si le bien est hypothéqué ou saisi : le notaire le vérifie avant la vente. » Sans contrôle : « Non examiné. » Jamais le numéro ni un document.

### Expiration et reconfirmation

1. L'expiration se calcule à la lecture, à partir de la date de la preuve et de la durée de son type ; seuls les rappels sont planifiés.
2. 14 jours après la dernière confirmation, la disponibilité passe à « Expiré » : « Dernière confirmation le 1er novembre 2026 par Agence Patio Tanger. À reconfirmer : cela ne veut pas dire que le bien est vendu. »
3. Deux jours avant, l'agent de l'annonce (à défaut les administrateurs) reçoit une notification ; puis un rappel par semaine après 30 jours d'expiration. L'annonce et son rang dans la recherche ne changent jamais.
4. Un clic sur « Confirmer la disponibilité » enregistre la date, l'agence et l'utilisateur, pour une ou plusieurs annonces.
5. Le propriétaire inscrit (bien de la bourse) ou le particulier voit « Votre bien est-il toujours en vente ? ». Un oui crée une confirmation à son nom. Un non n'archive rien : il prévient l'agence, ou propose au particulier de suspendre son annonce.
6. Un mandat arrivé à sa fin, `MANDATE_EXPIRED` ou `MANDATE_TERMINATED`, passe à « Expiré » ; le parcours de fin de mandat (SF-06) reste seul maître de l'annonce.
7. Au-delà de 90 jours sans visite terminée, la ligne Visites passe à « Expiré » et les cases cochées ne s'affichent plus.
8. 12 mois après le contrôle de l'agence, la ligne Annonceur passe à « Expiré ». 12 mois après le contrôle du titre foncier, la ligne passe à « Expiré » et l'équipe refait le contrôle si l'annonce est toujours en ligne.
9. Les durées sont les mêmes pour toutes les agences, réglées par l'équipe Atlas dans la console (SF-26).

### Exigences

| ID | Exigence | Lot |
|---|---|---|
| EX-PAS-001 | Le portail ne doit plus afficher « Bien vérifié » ni « Annonce vérifiée », en français comme en arabe. | 1 |
| EX-PAS-002 | Le texte envoyé à Mubawab et Avito ne doit plus contenir « Vérifié Atlas » ; il doit dire « Passeport du bien sur Atlas Immobilier : » suivi du lien `/verifie/<id>`. | 1 |
| EX-PAS-003 | L'espace propriétaire doit proposer « Faire contrôler le numéro de titre foncier » à la place de « Bien vérifié » ; le contrôle par l'équipe reste le même. | 1 |
| EX-PAS-004 | La bourse aux mandats ne doit plus afficher le badge « Bien vérifié ». | 1 |
| EX-PAS-005 | Chaque annonce publiée doit avoir un passeport avec les huit lignes du § 4, chacune avec statut, source et date quand elle existe. | 1 |
| EX-PAS-006 | Le statut de chaque ligne doit être calculé à la lecture, à partir de la date de la preuve et de la durée de son type. | 1 |
| EX-PAS-007 | Un agent, un manager ou un administrateur de l'agence qui publie doit pouvoir confirmer la disponibilité d'une annonce en un clic, et de plusieurs annonces à la fois. | 1 |
| EX-PAS-008 | L'expiration d'une preuve ne doit jamais changer le statut de l'annonce ni afficher « vendu » ou « indisponible ». | 1 |
| EX-PAS-009 | Les lignes Annonceur, Mandat, Prix, Surface, Charges et Visites doivent se remplir sans saisie nouvelle, à partir des données du § 3. | 1 |
| EX-PAS-010 | La ligne Titre foncier doit afficher la date et la portée du contrôle de l'équipe quand il a eu lieu, « Non examiné » sinon, et jamais le numéro ni un document. | 1 |
| EX-PAS-011 | Aucun nom d'agent, de propriétaire ou de client, aucune adresse précise ni aucun numéro de titre ne doit figurer dans un passeport public. | 1 |
| EX-PAS-012 | La fiche du portail et la page `/verifie/:id` doivent afficher le passeport et l'encadré des limites. | 1 |
| EX-PAS-013 | Chaque confirmation doit être gardée avec sa date, sa source et son auteur ; l'agence voit l'historique. | 1 |
| EX-PAS-014 | Un seul réglage de plateforme doit mettre le passeport en service pour toutes les agences et pouvoir le couper ; tant qu'il est coupé, le portail garde les badges actuels. | 1 |
| EX-PAS-015 | L'agent doit recevoir une notification deux jours avant l'expiration de la disponibilité, puis une par semaine après 30 jours d'expiration, et la liste doit compter les annonces à reconfirmer. | 2 |
| EX-PAS-016 | Le propriétaire inscrit d'un bien de la bourse, ou le particulier pour sa propre annonce, doit pouvoir confirmer ou démentir la disponibilité depuis son espace ; un démenti prévient l'agence sans archiver l'annonce. | 2 |
| EX-PAS-017 | L'équipe Atlas doit pouvoir régler la durée de validité de chaque type de preuve dans la console plateforme ; une durée vaut pour toutes les agences. | 2 |
| EX-PAS-018 | L'acheteur doit pouvoir comparer deux biens sur le portail, sans compte, ligne par ligne. | 3 |
| EX-PAS-019 | Le client doit pouvoir comparer deux biens recommandés depuis son espace client. | 3 |
| EX-PAS-020 | Chaque passeport doit afficher la liste « À vérifier avant de vous engager », calculée selon le § 9. | 3 |
| EX-PAS-021 | Chaque point de la liste doit pouvoir ouvrir le formulaire de contact avec la question préremplie, envoyée seulement quand l'acheteur appuie sur « Envoyer ». | 3 |
| EX-PAS-022 | Toutes les pages et tous les messages du passeport doivent exister en arabe, avec mise en page de droite à gauche. | 1 à 4 |
| EX-PAS-023 | Après un rendez-vous terminé, l'agent doit pouvoir cocher ce qu'il a vu (le logement, les parties communes, une surface cohérente avec l'annonce) ; la ligne Visites l'affiche et ne dit rien de ce qui n'est pas coché. | 2 |
| EX-PAS-024 | La vitrine, la page agence du portail et la ligne Annonceur doivent dire « Agence contrôlée par Atlas (RC et ICE) » à la place de « Badge Pro Vérifié », « Agence vérifiée » et « Vérifié Atlas ». | 1 |
| EX-PAS-025 | Avant d'être public, le passeport doit être visible des seules agences pendant 14 jours, avec un message qui les invite à confirmer leurs annonces. | 4 |

### UC-PAS1 — L'acheteur compare deux appartements

- **Déclencheur :** l'acheteur appuie sur « Comparer » sur deux fiches.
- **Préconditions :** passeport en service.
- **Scénario nominal :** 1. Le portail garde les deux annonces dans le navigateur. 2. L'acheteur ouvre le comparateur. 3. Il voit une disponibilité confirmée il y a deux jours d'un côté, expirée de l'autre. 4. Il appuie sur « Poser la question à l'agence » sous la ligne expirée.
- **Variantes et erreurs :** annonce hors ligne : « Cette annonce n'est plus en ligne. » Troisième ajout : « Le comparateur garde deux biens. Le plus ancien a été retiré. »
- **Exigences :** EX-PAS-018, 020, 021.

### UC-PAS2 — L'agent reconfirme ses annonces

- **Déclencheur :** notification « 4 annonces à reconfirmer d'ici deux jours ».
- **Préconditions :** annonces `PUBLISHED`.
- **Scénario nominal :** 1. L'agent ouvre la liste filtrée « À reconfirmer ». 2. Il appelle les propriétaires. 3. Il coche les annonces encore en vente et appuie sur « Confirmer la disponibilité ». 4. Les passeports portent la date du jour.
- **Variantes et erreurs :** bien vendu : l'agent l'archive par le parcours habituel (SF-05) ; pas de confirmation sur une annonce archivée ou suspendue.
- **Exigences :** EX-PAS-007, 013, 015.

### UC-PAS3 — Le propriétaire dément la disponibilité

- **Déclencheur :** la disponibilité de son bien expire dans moins de deux jours.
- **Préconditions :** mandat actif (bourse) ou annonce de particulier publiée.
- **Scénario nominal :** 1. Le propriétaire répond « Non, plus disponible ». 2. L'agence reçoit « Le propriétaire indique que le bien n'est plus disponible. » 3. Aucune confirmation nouvelle. 4. L'agence suspend ou archive l'annonce.
- **Exigences :** EX-PAS-008, 016.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-PAS-01 | Seuls l'annonceur (l'agence qui publie, ou le particulier pour sa propre annonce) et le propriétaire inscrit lié à l'agence par un mandat actif peuvent confirmer la disponibilité. | Service des preuves (à créer) |
| R-PAS-02 | Une confirmation n'est possible que sur une annonce `PUBLISHED`. | Idem |
| R-PAS-03 | Une confirmation vaut pour l'annonce, pas pour le bien. | Idem |
| R-PAS-04 | Un prix, une surface ou des charges modifiés prennent la date du jour ; l'ancienne valeur reste dans l'historique de l'agence, pas dans le passeport public. | Écoute des modifications d'annonce |
| R-PAS-05 | Une visite ne compte que si son rendez-vous est `COMPLETED` et rattaché à un dossier lié à l'annonce ; un rendez-vous annulé, déplacé ou marqué absent (SF-27) ne compte pas. | Calcul de la ligne Visites |
| R-PAS-06 | Mandat « Confirmé » si signé en ligne par les deux parties (SF-07) ; « Déclaré » si l'agence a marqué signé un mandat papier, avec « Le propriétaire a accepté ce mandat dans Atlas avec un code reçu par SMS le … » ; « Non documenté » sans mandat dans Atlas (toutes les annonces hors bourse). | Calcul de la ligne Mandat |
| R-PAS-07 | L'annonce d'un particulier affiche « Annonceur : particulier » et, si sa pièce d'identité a été contrôlée, la date du contrôle. | Calcul de la ligne Annonceur |
| R-PAS-08 | Le passeport n'influence pas le classement des annonces dans la recherche, même quand la disponibilité est expirée depuis longtemps. | Recherche du portail (inchangée) |

## 6. Modèle de données

Migration `Vnnn__Property_passport.sql` (numéro à fixer au moment du code).

- **`listing_proof_event`** : `id`, `org_id`, `annonce_id`, `appointment_id` (cases « vu »), `proof_type` (`AVAILABILITY`, `PRICE`, `SURFACE`, `CHARGES`, `VISIT_DETAIL`), `source_kind` (`AGENCY`, `OWNER`, `ATLAS_TEAM`), `source_user_id` (jamais public), `value_json`, `observed_at`, `created_at`. Une ligne par confirmation ou changement de valeur, jamais modifiée. Filtrée par agence comme les autres tables.
- **`organization.verified_at`** : date du dernier contrôle de l'agence ou de la pièce d'identité, remplie par `AgencyVerificationService.decide` et `VerificationService.setOwnerVerified` ; pour l'existant, date de l'événement d'audit.
- **`property.land_title_checked_at`** : date du contrôle du titre, remplie par `VerificationService.decideProperty` ; pour l'existant, date de l'événement d'audit.
- Durées par type de preuve dans les réglages de la plateforme (SF-26).
- Annonces publiées avant la fonction : prix, surface et charges prennent la date de publication.

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER | Visiteur |
|---|---|---|---|---|---|
| Lire le passeport public | Oui | Oui | Oui | Oui | Oui |
| Confirmer la disponibilité d'une annonce de l'agence | Oui | Oui | Ses annonces | Non | Non |
| Confirmer ou démentir la disponibilité de son bien | Non | Non | Non | Oui | Non |
| Cocher ce qui a été vu après une visite | Oui | Oui | Ses rendez-vous | Non | Non |
| Voir l'historique des confirmations | Oui | Oui | Ses annonces | Non | Non |
| Régler les durées, mettre en service ou couper | Équipe Atlas seulement (`SUPER_ADMIN`) | | | | |

## 8. API

| Méthode | Route | Rôle | Réponses |
|---|---|---|---|
| GET | `/api/v1/portal/verification/{annonceId}` | Public | Le passeport (lignes, statut, source, date, expiration, liste à vérifier). 404 si annonce inconnue ou agence suspendue. |
| GET | `/api/v1/portal/passports?ids=a,b` | Public | Deux passeports au plus ; une annonce hors ligne revient avec `published: false` et sans lignes. |
| POST | `/api/v1/annonces/availability-confirmations` | `ADMIN`, `MANAGER`, `PRO` | Liste d'annonces (200 au plus). 200 ; 409 `ANNONCE_NOT_PUBLISHED` ; 403 pour l'annonce d'un autre agent (`PRO`). |
| GET | `/api/v1/annonces/{id}/passport/history` | `ADMIN`, `MANAGER`, `PRO` | Historique des confirmations et des changements de valeur. |
| PATCH | `/api/v1/appointments/{id}` (champ `seenItems`) | `ADMIN`, `MANAGER`, `PRO` | Cases « vu » d'un rendez-vous `COMPLETED` ; 409 sinon. |
| POST | `/api/v1/owner/properties/{id}/availability` | `OWNER` | `{ "available": true \| false }`. 409 sans mandat actif ou annonce publiée. |
| GET | `/api/v1/client-space/{token}/passports?ids=a,b` | Lien d'espace client | Passeports de deux biens recommandés ; 404 pour un bien non recommandé. |

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/annonces/:id` | Fiche du portail | Résumé sous le prix (« Disponibilité : Confirmée le 18 novembre 2026 · Agence Baie Nord »), section « Passeport du bien » (une ligne dépliable par preuve), bouton « Comparer », liste « À vérifier », encadré des limites |
| `/verifie/:id` | Page publique du passeport | Même contenu ; garde le message actuel pour une annonce inconnue ou hors ligne |
| `/comparer?ids=a,b` | Comparateur | Deux biens côte à côte, une ligne par preuve ; sélection gardée dans le navigateur |
| `/espace-client/:token`, onglet « Biens pour vous » | Espace client | Passeport de chaque bien recommandé, comparaison de deux d'entre eux |
| `/pro/annonces` | Liste des annonces | Colonne « Disponibilité », filtre « À reconfirmer », confirmation d'une ou plusieurs annonces |
| Fiche annonce (agence), onglet « Passeport » | Agence | Aperçu public, historique, liens pour compléter surface et charges |
| Fiche rendez-vous terminé | Agence | Trois cases facultatives : « Vu : le logement », « Vu : les parties communes », « Surface cohérente avec l'annonce » |
| Espace propriétaire, fiche du bien | Propriétaire | « Votre bien est-il toujours en vente ? » ; « Faire contrôler le numéro de titre foncier » |
| Bourse aux mandats (agence) | Fiche d'une demande | Lignes Annonceur et Titre foncier à la place de « Bien vérifié » |
| Vitrine, page agence | Public | « Agence contrôlée par Atlas (RC et ICE) » |

Liste « À vérifier avant de vous engager » :
- disponibilité expirée ou non documentée : « Demandez à l'agence de confirmer que le bien est toujours en vente. » ;
- toujours : « Comparez la surface annoncée avec un plan ou un mesurage. » ;
- charges non documentées : « Demandez le montant des charges et un appel de charges récent au syndic. » ; déclarées : « Demandez le dernier appel de charges pour confirmer le montant. » ;
- pas de visite depuis 90 jours : « Demandez une visite pour voir l'état actuel du logement. » ;
- toujours : « Faites vérifier la propriété et les éventuelles charges sur le titre par le notaire. »

Encadré des limites : « Ce passeport dit qui a fourni chaque information et quand. Atlas Immobilier ne garantit ni la disponibilité, ni l'état, ni la situation juridique du bien. Il ne remplace ni une expertise technique, ni les vérifications du notaire. »

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Disponibilité expirant dans deux jours ; puis chaque semaine après 30 jours d'expiration | Agent de l'annonce, à défaut administrateurs | In-app ; e-mail en résumé quotidien si activé | Non |
| Disponibilité expirant dans deux jours (bourse ou particulier) | Propriétaire | Espace propriétaire ; WhatsApp si consentement existant (SF-09) | Oui pour WhatsApp |
| Le propriétaire indique « plus disponible » | Agent et administrateurs | In-app | Non |
| Mise en service : 14 jours réservés aux agences | Administrateurs de toutes les agences | In-app et e-mail | Non |

## 11. Conformité et sécurité

- Aucune donnée personnelle dans le passeport public : ni nom, ni téléphone, ni adresse précise, ni numéro de titre. Les visites sont comptées, sans dire qui a visité.
- Chaque phrase attribue l'information à sa source ; Atlas ne déclare rien en son nom sur le bien. Les textes des statuts, de la ligne Titre foncier et de l'encadré passent par le juriste avant la mise en service.
- Une agence ne confirme que ses propres annonces ; isolation par agence comme les autres données.
- Confirmation en masse limitée à 200 annonces par appel, journalisée.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-PAS-01 | EX-PAS-001 | Étant donné une annonce d'une agence contrôlée avec titre contrôlé, passeport en service, quand on ouvre la fiche en français ou en arabe, alors aucun « vérifié » ni « موثّق » n'apparaît. | Vitest `annonce-detail` |
| CA-PAS-02 | EX-PAS-002 | Étant donné un flux Mubawab généré, quand on lit le texte d'une annonce, alors il contient « Passeport du bien sur Atlas Immobilier » et le lien, pas « Vérifié Atlas ». | JUnit `ListingVerificationService` |
| CA-PAS-03 | EX-PAS-006, 008 | Étant donné une disponibilité confirmée il y a 15 jours, quand on lit le passeport, alors la ligne est « Expiré », dit « À reconfirmer », et l'annonce reste `PUBLISHED`. | JUnit, horloge fixée |
| CA-PAS-04 | EX-PAS-007 | Étant donné trois annonces publiées d'un agent, quand il les confirme ensemble, alors les trois passeports portent la date du jour et le nom de l'agence. | E2E MockMvc |
| CA-PAS-05 | EX-PAS-007 | Étant donné une annonce archivée, quand on demande sa confirmation, alors 409 `ANNONCE_NOT_PUBLISHED`. | E2E MockMvc |
| CA-PAS-06 | EX-PAS-010, 011 | Étant donné un bien au titre contrôlé, quand on lit le passeport public, alors la ligne Titre foncier donne la date et la portée du contrôle, sans numéro, nom ni adresse. Sans contrôle : « Non examiné ». | E2E MockMvc |
| CA-PAS-07 | EX-PAS-009 | Étant donné deux rendez-vous terminés et un annulé, quand on lit la ligne Visites, alors elle compte deux visites et date la plus récente. | JUnit |
| CA-PAS-08 | EX-PAS-016 | Étant donné un propriétaire avec mandat actif, quand il répond « Non, plus disponible », alors l'agence est prévenue et l'annonce reste publiée. | E2E MockMvc |
| CA-PAS-09 | EX-PAS-018 | Étant donné deux biens au comparateur, quand on en ajoute un troisième, alors le plus ancien sort et le message s'affiche. | Playwright |
| CA-PAS-10 | EX-PAS-020, 021 | Étant donné des charges non documentées, quand on appuie sur « Poser la question à l'agence », alors le formulaire s'ouvre prérempli et rien ne part avant « Envoyer ». | Playwright |
| CA-PAS-11 | EX-PAS-014 | Étant donné le réglage coupé, quand on ouvre une fiche, alors les badges actuels s'affichent et aucun passeport ; allumé, le passeport s'affiche pour toutes les agences sans badge « vérifié ». | Vitest + E2E MockMvc |
| CA-PAS-12 | EX-PAS-023 | Étant donné un rendez-vous terminé où seul « le logement » est coché, quand on lit la ligne Visites, alors elle dit « Vu par l'agence : logement » et ne cite pas les parties communes. | JUnit |
| CA-PAS-13 | EX-PAS-024 | Étant donné la vitrine et la page agence en français et en arabe, quand on les ouvre, alors « Agence contrôlée par Atlas (RC et ICE) » remplace toute mention « vérifié » de l'agence. | Vitest |

## 13. Indicateurs

- Part des annonces publiées avec une disponibilité confirmée depuis moins de 14 jours (cible proposée : 70 % un mois après la mise en service).
- Délai médian entre expiration et reconfirmation.
- Taux de contact sur les annonces confirmées contre les annonces expirées.
- Usage du comparateur et des questions préremplies.
- Plaintes « bien déjà vendu » remontées par les agences ou les acheteurs.
- Bilan après 8 semaines pour revoir les durées de 14 et 90 jours.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-PAS-01 | Quand livrer ? | « Tout après » : après le lancement de mars 2027 ; les badges actuels restent visibles au lancement | 2026-12-24 | Adel |
| D-PAS-02 | Contrôle du titre foncier par l'équipe | « Le garder » : la ligne donne la date et dit ce que le contrôle prouve et ne prouve pas ; jamais le numéro | 2026-12-24 | Adel |
| D-PAS-03 | Durée de la disponibilité | 14 jours | 2026-12-24 | Adel |
| D-PAS-04 | Ce que l'agence a vu en visite | « Ajouter ce qui est vu » : trois cases (logement, parties communes, surface) | 2026-12-24 | Adel |
| D-PAS-05 | Disponibilité expirée depuis longtemps | « Rappel seulement » : un rappel par semaine, aucun effet sur l'annonce ni la recherche | 2026-12-24 | Adel |
| D-PAS-06 | Justificatif de charges | Pas à la mise en service | 2026-12-24 | Adel |
| D-PAS-07 | Mot « vérifié » sur la vitrine et la page agence | « Agence contrôlée par Atlas (RC et ICE) » | 2026-12-24 | Adel |
| D-PAS-08 | Pilote | « Toutes les agences » : pas de pilote, mise en service pour toutes | 2026-12-24 | Adel |
| D-PAS-09 | Annonces de particuliers | Passeport affiché ; le particulier confirme lui-même | 2026-12-24 | Adel |
| D-PAS-10 | Date | Mi-juin à mi-juillet 2027 ; le module comptable (SF-25) glisse d'environ trois semaines | 2026-12-24 | Adel |
| D-PAS-11 | Période réservée aux agences | 14 jours avant que le passeport soit public | 2026-12-24 | Adel |
| D-PAS-12 | Validité du contrôle de titre | 12 mois, puis l'équipe refait le contrôle si l'annonce est toujours en ligne | 2026-12-24 | Adel |
| Q-PAS-13 | Durées de l'annonceur (12 mois) et des visites (90 jours) | Proposition, à revoir au bilan des 8 semaines | — | — |
