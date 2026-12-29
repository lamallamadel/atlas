# SF-15 Socle des intégrations : chaque membre relie ses propres outils depuis un seul écran

> **Type** : TO-BE (s'appuie sur la connexion d'agenda existante, AS-IS)  
> **Statut** : Brouillon. Périmètre et calendrier décidés par Adel le 2026-12-15 (CH-016) ; les quatre propositions de la section 14 validées par Adel le 2026-12-29.  
> **Source de vérité** : Oui (connexions, jetons, états, écran Paramètres → Intégrations, règles communes à toutes les intégrations des utilisateurs)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-29, sur la branche `feat/sf15-socle-integrations` (partie de `master` au commit `57e7025`) : 14 exigences faites sur 17, les 3 partielles se terminent avec les applications (SF-17, SF-19)  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-08_modules_paliers.md` (option `addon.integrations`)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-16_agenda.md` à `SF-24_notion.md` (une spec par application)  
- `docs/atlas-immobilier/03_architecture/08_securite_multi_agence.md` (isolation)  
- `docs/atlas-immobilier/04_qa_prod/05_securite_conformite.md` (loi 09-08, CNDP)

## 1. En bref

Les agents et les responsables d'agence travaillent déjà dans Gmail, Outlook, Google Agenda, Drive, HubSpot, Slack ou Notion. Aujourd'hui, seul l'agenda Google ou Outlook se relie à Atlas, depuis la carte « Mon agenda » de Paramètres → Intégrations, à côté des flux Mubawab et Avito. Cette spec pose le **socle commun** à toutes les applications que les membres relient eux-mêmes : un modèle de connexion unique, le stockage chiffré des jetons, leur renouvellement, les états (connectée, à reconnecter, en erreur, déconnectée), la déconnexion et l'effacement des données, le journal, et un **écran unique** qui liste toutes les applications.

Chaque application a sa propre spec (SF-16 à SF-24) pour ce qu'elle fait ; elles renvoient ici pour tout ce qui est commun.

Calendrier décidé le 2026-12-15 : socle et écran en **vague A (janvier 2027)**, avant les applications de la vague B (février) et de la vague C (juillet à septembre, décalée le 2026-12-15 pour faire passer le module comptable SF-25 d'avril à juin, CH-018).

| Vague | Applications | Spec |
|---|---|---|
| A (janvier 2027) | Socle, écran Intégrations, agenda complété | SF-15, SF-16 |
| B (février 2027) | Gmail et Outlook, contacts, Drive et OneDrive | SF-17, SF-18, SF-19 |
| B2 (février à début mars 2027) | API publique ouverte : livrée en décembre 2026 (lots 3.1 à 3.5) | SF-20 |
| Comptabilité (avril à juin 2027, pilote fin juin) | Odoo, puis Hisab en fin d'année | SF-25 |
| C (juillet à septembre 2027) | HubSpot, Google Sheets, Slack et Teams, Notion, Zapier et Make | SF-20 à SF-24 |

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent | `PRO` | Relie et délie ses propres comptes (agenda, e-mail, contacts, fichiers) |
| Manager | `MANAGER` | Comme l'agent ; voit en plus l'état des connexions de l'agence, sans leur contenu |
| Administrateur d'agence | `ADMIN` | Comme le manager ; relie les comptes de l'agence (HubSpot, Slack ou Teams, Notion, Sheets) ; autorise ou interdit chaque application pour l'agence |
| Équipe Atlas | `SUPER_ADMIN` | Active l'option, suspend une application pour toutes les agences en cas d'incident, consulte le journal technique |
| Éditeur tiers (Google, Microsoft, HubSpot, Slack, Notion) | aucun | Délivre et révoque les autorisations |

## 3. Périmètre

**Inclus :**

- Deux portées de connexion : **personnelle** (un membre relie son compte ; ses données restent les siennes) et **d'agence** (l'administrateur relie un compte partagé par l'agence).
- Le parcours de connexion OAuth commun : choix de l'application, écran de consentement de l'éditeur, retour vers Atlas, enregistrement.
- Le stockage chiffré des jetons, leur renouvellement automatique, la détection d'une autorisation retirée.
- Les états d'une connexion et ce que voit l'utilisateur dans chacun.
- La déconnexion, avec révocation chez l'éditeur et effacement des données importées selon le choix de l'utilisateur.
- L'écran Paramètres → Intégrations, qui remplace l'écran actuel et garde les cartes Mubawab, Avito et WhatsApp.
- Le journal des connexions, déconnexions et erreurs.
- Les réglages de l'agence : quelles applications ses membres ont le droit de relier.

**Exclu :**

- Ce que fait chaque application : SF-16 à SF-24.
- Les fournisseurs d'Atlas lui-même (Meta, Twilio, DocuSign, Stripe) : SF-07, SF-09, SF-08.
- Les flux Mubawab et Avito : SF-05 et SF-12 (seule leur carte reste sur l'écran).
- Les clés d'API et webhooks de l'agence : SF-12 et SF-20.

## 4. Exigences et parcours

| ID | Exigence | État |
|---|---|---|
| EX-INT-001 | Paramètres → Intégrations doit lister toutes les applications disponibles, regroupées par usage (Agenda, E-mail, Contacts, Fichiers, CRM et tableurs, Messagerie d'équipe, Automatisation, Annonces), avec l'état de la connexion du membre et, pour les connexions d'agence, celui de l'agence. | Fait (écran : cartes par usage, `integration-apps.component.ts` ; état du membre et de l'agence) |
| EX-INT-002 | Un membre doit pouvoir relier un compte personnel en trois actions au plus depuis la carte de l'application, sans quitter Atlas autrement que pour l'écran de consentement de l'éditeur. | Fait (« Relier », « Continuer chez l'éditeur », consentement) |
| EX-INT-003 | Avant la redirection, Atlas doit dire en une phrase ce que l'application va lire et écrire, et ce qui sera rattaché aux dossiers. | Fait (phrase « ce qui sera lu et écrit » avant le départ, `PRODUCT_ACCESS`) |
| EX-INT-004 | Le retour de l'éditeur doit être refusé si l'état signé est absent, expiré (plus de 10 minutes) ou émis pour un autre membre, ou s'il n'arrive pas dans le navigateur qui a lancé la connexion (lien de consentement transmis à un tiers) ; le membre voit « La connexion a expiré. Recommencez depuis Paramètres → Intégrations. » | Fait (état haché 10 min ; navigateur prouvé par un cookie `HttpOnly`, `SameSite=Lax` posé au départ, empreinte en base, V209 → `?connexion=autre-navigateur` ; retour `?connexion=` dit à l'écran) |
| EX-INT-005 | Les jetons doivent être chiffrés au repos et ne jamais apparaître dans une réponse d'API, un journal ou un export. | Fait (jetons chiffrés, jamais dans une réponse, CA-INT-003) |
| EX-INT-006 | Un jeton d'accès doit être renouvelé automatiquement avant son expiration, sans action du membre. | Fait (deux minutes avant l'échéance ; un jeton refusé avant son échéance est renouvelé et l'appel refait une fois ; chaque nuit, une connexion sans renouvellement ni synchronisation depuis 7 jours est renouvelée, `IntegrationTokenService.check`, pour que l'éditeur ne laisse pas expirer son jeton) |
| EX-INT-007 | Une connexion dont l'autorisation a été retirée chez l'éditeur ou dont le renouvellement échoue doit passer à « À reconnecter », suspendre ses synchronisations et le signaler au membre dans l'application et par e-mail, une seule fois. | Fait (état, journal, notification et e-mail une fois ; seul un renouvellement refusé fait passer à reconnecter, pas un jeton d'accès refusé ; le contrôle de nuit voit un retrait chez l'éditeur sans attendre une synchronisation) |
| EX-INT-008 | Une erreur passagère de l'éditeur (indisponibilité, limite de débit) doit être retentée avec un délai croissant et ne doit pas faire passer la connexion à « À reconnecter ». | Fait (délai croissant, pause `Retry-After`, en retard après 24 h ; l'agenda lit 429 et le 403 « rateLimitExceeded » de Google comme une limite de débit, plus comme un accès retiré ; une panne pendant le contrôle de nuit ne retarde rien) |
| EX-INT-009 | Un membre doit pouvoir déconnecter une application à tout moment ; Atlas doit révoquer l'autorisation chez l'éditeur et effacer les jetons. | Fait (révocation au mieux, jetons effacés même en échec ; bouton « Déconnecter ») |
| EX-INT-010 | À la déconnexion, le membre doit choisir entre garder ce qui a déjà été rattaché aux dossiers ou l'effacer ; le choix par défaut est de garder. | Partiel (socle fait : choix garder/effacer à l'écran, garder par défaut, `IntegrationCloseHook` reçoit le choix, `PURGED` au journal ; l'agenda retire ses événements ; l'effacement des e-mails rattachés est fait avec SF-17 lot 1 ; celui des fichiers vient avec SF-19) |
| EX-INT-011 | Quand un membre quitte l'agence (compte désactivé), toutes ses connexions personnelles doivent être révoquées et effacées dans l'heure ; ce qu'il avait rattaché aux dossiers reste à l'agence. | Partiel (socle fait : à la désactivation par l'écran Équipe, rattrapage horaire, jamais d'effacement ; les connexions d'agence qu'il avait reliées restent, R-INT-02 ; ses e-mails restent dans les dossiers depuis SF-17 lot 1, la fermeture sans effacement ne retire rien) |
| EX-INT-012 | L'administrateur doit pouvoir autoriser ou interdire chaque application pour son agence ; une application interdite n'apparaît plus aux membres et leurs connexions existantes sont déconnectées après confirmation. | Fait (onglet « Agence » : interrupteurs, confirmation avec le nombre de connexions fermées) |
| EX-INT-013 | Le manager et l'administrateur doivent voir, pour chaque membre, quelles applications sont reliées et leur état, sans voir le contenu (e-mails, fichiers, événements). | Fait (onglet « Agence » : connexions des membres, sans compte ni contenu) |
| EX-INT-014 | Chaque connexion, renouvellement en échec, déconnexion et effacement doit être inscrit au journal d'audit avec le membre, l'application et la date. | Fait (journal `integration_event`, 12 mois ; lu par l'équipe Atlas dans *Plateforme → Applications reliées*, `GET /api/v1/admin/integrations/events`, sans jeton ni compte relié) |
| EX-INT-015 | Une application dont la vérification par l'éditeur n'est pas encore obtenue doit être proposée seulement aux comptes inscrits comme testeurs, avec la mention « Accès anticipé ». | Fait (mention « Accès anticipé », carte sans « Relier » et refus pour les non-testeurs ; testeurs inscrits depuis *Plateforme → Applications reliées*, 100 adresses au plus par éditeur, toutes applications comprises) |
| EX-INT-016 | L'équipe Atlas doit pouvoir suspendre une application pour toutes les agences ; ses cartes affichent alors « Momentanément indisponible » et aucune synchronisation ne part. | Fait (mention « Momentanément indisponible », aucun appel ni contrôle en `SUSPENDUE` ; suspendre et rouvrir depuis *Plateforme → Applications reliées*, qui dit d'abord combien de connexions seront mises en pause) |
| EX-INT-017 | Une connexion personnelle ne doit jamais donner à un autre membre accès au compte relié ; seules les données rattachées à un dossier sont visibles des autres membres, selon les droits du dossier. | Partiel (socle fait : connexion d'un autre membre introuvable, compte relié jamais montré à autrui ; les e-mails rattachés suivent les droits du dossier et la recherche ne lit que la boîte du membre depuis SF-17 lot 1 ; les fichiers viennent avec SF-19) |

### UC-INT1 — Un agent relie une application personnelle

- **Déclencheur :** l'agent ouvre Paramètres → Intégrations et choisit « Relier » sur une carte (par exemple Gmail).
- **Préconditions :** l'application est autorisée pour l'agence (EX-INT-012) et n'est pas suspendue ; l'option `addon.integrations` est active pour l'agence.
- **Scénario nominal :**
  1. Atlas affiche ce que l'application va lire et écrire (EX-INT-003) et le bouton « Continuer chez Google ».
  2. L'agent consent chez l'éditeur.
  3. L'éditeur renvoie vers Atlas ; Atlas vérifie l'état signé, échange le code contre les jetons, les chiffre et les enregistre.
  4. La carte passe à « Connectée : adresse@exemple.ma » ; la première synchronisation démarre en arrière-plan ; un bandeau dit « Première synchronisation en cours ».
- **Variantes et erreurs :**
  - L'agent refuse chez l'éditeur : retour sur la carte avec « Connexion annulée. Rien n'a été relié. »
  - L'agent n'accorde qu'une partie des autorisations (Google le permet) : la carte passe à « Connectée, autorisations incomplètes » et liste ce qui ne marchera pas, avec « Compléter ».
  - État expiré : message de EX-INT-004.
  - Compte déjà relié par un autre membre de la même agence : refus avec « Ce compte est déjà relié par un autre membre de l'agence. » (R-INT-03).
- **Exigences :** EX-INT-001 à 006, 015, 017.

### UC-INT2 — Une connexion doit être reconnectée

- **Déclencheur :** le renouvellement échoue de façon définitive (autorisation retirée, mot de passe changé, compte suspendu chez l'éditeur).
- **Scénario nominal :**
  1. La connexion passe à « À reconnecter » ; les synchronisations s'arrêtent.
  2. L'agent reçoit une notification dans l'application et un e-mail : « Votre connexion Gmail doit être renouvelée. Rien n'est perdu ; la synchronisation reprendra après la reconnexion. »
  3. Il choisit « Reconnecter » ; le parcours UC-INT1 reprend ; la synchronisation repart de la dernière position connue.
- **Variantes et erreurs :** l'agent ne fait rien pendant 30 jours : la connexion passe à « Déconnectée », les jetons sont effacés, ce qui a été rattaché reste (R-INT-06).
- **Exigences :** EX-INT-007, 008, 014.

### UC-INT3 — Un agent déconnecte une application

- **Déclencheur :** « Déconnecter » sur la carte.
- **Scénario nominal :**
  1. Atlas demande : « Garder les éléments déjà rattachés aux dossiers » (par défaut) ou « Les effacer aussi ».
  2. Atlas révoque l'autorisation chez l'éditeur, efface les jetons, arrête les synchronisations, applique le choix.
  3. La carte revient à « Non connectée ».
- **Variantes et erreurs :** la révocation chez l'éditeur échoue : les jetons sont quand même effacés côté Atlas, l'échec est journalisé et le membre voit « Déconnectée. Vous pouvez aussi retirer l'accès d'Atlas dans les réglages de votre compte Google. »
- **Exigences :** EX-INT-009, 010, 014.

### UC-INT4 — L'administrateur règle les applications de l'agence

- **Déclencheur :** l'administrateur ouvre l'onglet « Agence » de Paramètres → Intégrations.
- **Scénario nominal :** il voit chaque application avec un interrupteur « Autorisée pour les membres », le nombre de membres connectés et leur état ; il relie les comptes d'agence (HubSpot, Slack ou Teams, Notion, Google Sheets).
- **Variantes et erreurs :** il interdit une application déjà utilisée : « 4 membres l'utilisent. Leurs connexions seront déconnectées et ce qui a été rattaché aux dossiers sera gardé. Continuer ? »
- **Exigences :** EX-INT-012, 013.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-INT-01 | Une connexion personnelle appartient à un membre et à une agence. Elle n'est jamais partagée ni transférée à un autre membre. | Socle des connexions (à créer) |
| R-INT-02 | Une connexion d'agence est créée et retirée par un `ADMIN`. Elle reste valide si l'administrateur qui l'a créée quitte l'agence, mais l'agence est prévenue et invitée à la relier avec un autre compte. | Socle des connexions : `linked_by` (V258) ; au départ du membre (écran Équipe ou rattrapage horaire), les administrateurs reçoivent une notification et un e-mail, une fois, `LINKER_LEFT` au journal |
| R-INT-03 | Un même compte externe (même éditeur, même identifiant de compte) ne peut être relié qu'une fois par agence. | Socle des connexions |
| R-INT-04 | Atlas ne demande à l'éditeur que les autorisations nécessaires aux fonctions décrites dans la spec de l'application ; toute autorisation en plus passe par une mise à jour de la spec. | Configuration des fournisseurs |
| R-INT-05 | Seules les données rattachées à un dossier, un contact ou un rendez-vous de l'agence sont enregistrées dans Atlas. Le reste du compte relié est lu pour trouver ces éléments et n'est pas conservé. | Chaque synchronisation (SF-16 à SF-19) |
| R-INT-06 | Une connexion « À reconnecter » depuis 30 jours passe à « Déconnectée » et ses jetons sont effacés. | Tâche planifiée du socle |
| R-INT-07 | Une synchronisation (agenda, contacts, e-mails) est une tâche planifiée, pas un envoi de la file commune : chaque passage reprend l'état réel, rien n'est donc à rejouer. Une erreur passagère espace les essais de la connexion (1, 5, 15, 60 puis 240 minutes, ou le délai demandé par l'éditeur s'il est plus long) ; après 24 h sans succès, la connexion passe « En erreur » et son titulaire est prévenu. Les envois (messages, comptabilité) gardent leur file avec reprise (ADR 0001). Texte corrigé le 2026-12-29. | Socle |
| R-INT-08 | Une limite de débit de l'éditeur (réponse 429) met en pause les synchronisations de cette connexion jusqu'au délai indiqué par l'éditeur. | Socle |
| R-INT-09 | Toute synchronisation vérifie, avant d'écrire, que l'agence de la connexion est celle des objets touchés (isolation, ADR 0005). | Socle |
| R-INT-10 | Une application réservée aux testeurs (EX-INT-015) n'est proposée qu'aux adresses inscrites par l'équipe Atlas, dans la limite fixée par l'éditeur (100 utilisateurs pour Google). | Socle, réglage `SUPER_ADMIN` : la limite compte les adresses distinctes de l'éditeur, toutes applications comprises (Agenda, Gmail, Contacts et Drive partagent le client OAuth Google) |

### Cycle de vie d'une connexion

| État | Ce que voit le membre | Passe à |
|---|---|---|
| `CONNECTEE` | « Connectée : <compte> », date de dernière synchronisation | `A_RECONNECTER`, `EN_ERREUR`, `DECONNECTEE` |
| `INCOMPLETE` | « Connectée, autorisations incomplètes » et ce qui manque | `CONNECTEE` (après « Compléter »), `DECONNECTEE` |
| `EN_ERREUR` | « Synchronisation en retard » (erreurs passagères répétées depuis plus de 24 h) | `CONNECTEE`, `A_RECONNECTER` |
| `A_RECONNECTER` | « À reconnecter » et le bouton | `CONNECTEE`, `DECONNECTEE` (30 jours, R-INT-06) |
| `DECONNECTEE` | « Non connectée » | `CONNECTEE` |
| `SUSPENDUE` | « Momentanément indisponible » (décision de l'équipe Atlas) | état précédent |

## 6. Modèle de données

Tables créées par `V207__Integration_connections.sql` (lot 1.1, 2026-12-18 ; ADR 0007 : lancée à la main en production), entités dans `backend/.../integrations/connections/`. Écarts avec la proposition d'origine :

- `integration_connection` ajoute `status_before_suspension` (rendu à la levée d'une suspension, EX-INT-016), `failure_count`, `failing_since`, `next_attempt_at` (essais à délai croissant et `Retry-After`, R-INT-07 et R-INT-08) et `reconnect_notified_at` (une seule notification par épisode, EX-INT-007). Le statut ne change que par `IntegrationConnection.moveTo`, qui le date ; une connexion `DECONNECTEE` n'a plus de jeton (règle `integration-deconnectee-sans-jeton` de `DataInvariants`).
- `integration_org_setting` porte aussi `provider` : l'administrateur autorise ou interdit une application (Gmail), pas tout un usage. Sans ligne, l'application est autorisée.
- `integration_event` est une table propre, sans jeton ni contenu, gardée 12 mois.
- Côté plateforme, `integration_app_status` (application suspendue ou en accès anticipé) et `integration_tester` (testeurs inscrits par l'équipe Atlas), sans filtre d'agence (`UnfilteredEntities`, `PLATFORM`).
- La reprise de `calendar_connection` est faite par `V208__Calendar_on_integrations.sql` (lot 1.4), qui branche l'agenda sur le socle.
- `V258__Integration_linked_by.sql` (2026-12-29, à lancer à la main) ajoute `linked_by` (membre qui a relié le compte, remis à chaque liaison ; reprise : `created_by` quand il n'est pas `system`) et `owner_left_notified_at` (avis R-INT-02 envoyé une fois).

Proposition d'origine :

- `integration_connection` : `id`, `org_id`, `user_id` (vide pour une connexion d'agence), `provider` (`GOOGLE`, `MICROSOFT`, `HUBSPOT`, `SLACK`, `NOTION`, `ODOO`, `HISAB`), `product` (`CALENDAR`, `MAIL`, `CONTACTS`, `FILES`, `CRM`, `SHEETS`, `CHAT`, `NOTES`, `ACCOUNTING`), `scope_level` (`USER`, `ORG`), `account_id`, `account_label`, `granted_scopes`, `access_token` et `refresh_token` chiffrés, `token_expires_at`, `status`, `status_since`, `last_sync_at`, `sync_cursor`, `last_error_code`, `created_at`, `created_by`. Unicité (`org_id`, `provider`, `account_id`, `product`).
- `integration_oauth_state` : remplace `calendar_oauth_state` (même rôle, toutes applications).
- `integration_org_setting` : `org_id`, `product`, `allowed` (vrai par défaut pour les applications de la vague en cours).
- `integration_event` : journal des connexions, erreurs et effacements (ou réutilisation de l'audit existant).
- Reprise (fait, V208) : les lignes de `calendar_connection` deviennent des `integration_connection` `GOOGLE` ou `MICROSOFT` `CALENDAR`, portée `USER` (`CONNECTED` → `CONNECTEE`, `RECONNECT` → `A_RECONNECTER`, jetons recopiés tels quels, déjà chiffrés avec la même clé ; sans adresse connue, `account_id` = `agenda-<id>`). Les tables `calendar_event_link` et `calendar_busy_block` restent propres à l'agenda (SF-16) et pointent vers la connexion du socle par `integration_connection_id` ; leur ancienne colonne `connection_id` devient facultative. `calendar_connection` et `calendar_oauth_state` ne sont plus lues ni écrites ; elles seront supprimées au lot 1.6.
- L'agenda s'inscrit au socle par `CalendarConnector` (Google Agenda, Outlook). À la fermeture d'une connexion, `IntegrationCloseHook` laisse l'agenda retirer ses événements tant que les jetons sont là. Le retour OAuth est désormais `/api/v1/portal/integrations/oauth/callback`, qui renvoie l'agenda vers son écran (`/pro/parametres/agenda?agenda=connecte|refus|erreur`) : **cette adresse doit être déclarée chez Google et Microsoft** avant la mise en production.

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER | SUPER_ADMIN | Visiteur |
|---|---|---|---|---|---|---|
| Relier ou délier ses comptes personnels | Oui | Oui | Oui | Non | Oui | Non |
| Relier ou délier les comptes de l'agence | Oui | Non | Non | Non | Oui | Non |
| Autoriser ou interdire une application pour l'agence | Oui | Non | Non | Non | Oui | Non |
| Voir l'état des connexions des membres (sans contenu) | Oui | Oui | Non | Non | Oui | Non |
| Gérer la liste des testeurs, suspendre une application | Non | Non | Non | Non | Oui | Non |

Aujourd'hui, la connexion d'agenda est ouverte aux rôles `ADMIN` et `PRO` seulement (`CalendarController`) : le `MANAGER` n'y a pas accès. Le socle l'ouvre à tous les membres (voir SF-16).

## 8. API

Construite au lot 1.3 (`integrations/connections/`). Aucune réponse ne contient de jeton. Les routes d'agence portent le module `addon.integrations` (403 `FEATURE_DISABLED` s'il est coupé). Produit et éditeur s'écrivent en minuscules dans l'adresse (`/notes/notion`) ; inconnus → 400 `UNKNOWN_INTEGRATION`. La portée (membre ou agence) découle du produit : comptabilité, CRM et messagerie d'équipe se relient pour l'agence.

| Méthode | Route | Rôle | Réponses |
|---|---|---|---|
| `GET` | `/api/v1/integrations/catalog` | membres | 200 : applications qu'Atlas sait relier, sauf celles que l'agence interdit, avec la connexion du membre (ou de l'agence) et les mentions accès anticipé / suspendue |
| `POST` | `/api/v1/integrations/{product}/{provider}/connect` | membres ; `ADMIN` pour une application d'agence | 200 `{authorizationUrl}` ; 403 interdite (`INTEGRATION_FORBIDDEN`) ou réservée aux testeurs (`INTEGRATION_EARLY_ACCESS`) ; 409 suspendue (`INTEGRATION_SUSPENDED`) ou non configurée (`PROVIDER_NOT_CONFIGURED`) |
| `GET` | `/api/v1/portal/integrations/oauth/callback` | aucun (état signé) | 302 vers `/pro/parametres/integrations?connexion=ok|incomplete|refus|expiree|deja-relie|indisponible|erreur&app=<produit>-<éditeur>` |
| `DELETE` | `/api/v1/integrations/connections/{id}?purge=false` | propriétaire de la connexion ou `ADMIN` pour l'agence | 204 ; 404 pour la connexion d'un autre membre |
| `POST` | `/api/v1/integrations/connections/{id}/sync` | propriétaire | 202 ; 409 `CONNECTION_NOT_ACTIVE` si la connexion ne synchronise pas |
| `GET` | `/api/v1/integrations/members` | `ADMIN`, `MANAGER` | 200 : membres et état de leurs connexions, connexions de l'agence ; ni compte relié ni contenu |
| `GET` | `/api/v1/integrations/settings` | `ADMIN`, `MANAGER` | 200 : applications autorisées ou interdites, nombre de connexions ouvertes |
| `PUT` | `/api/v1/integrations/settings/{product}/{provider}` | `ADMIN` | 200 `{allowed, closed}` ; interdire une application encore reliée sans `confirm: true` → 409 `CONFIRMATION_REQUIRED` avec `affected` |
| `GET` | `/api/v1/admin/integrations` | `SUPER_ADMIN` | 200 : état plateforme de chaque application, testeurs, connexions ouvertes |
| `PUT` | `/api/v1/admin/integrations/{product}/{provider}/suspended` | `SUPER_ADMIN` | 200 `{suspended, connections}` : connexions passées à `SUSPENDUE` puis rendues à leur état d'avant |
| `PUT` | `/api/v1/admin/integrations/{product}/{provider}/early-access` | `SUPER_ADMIN` | 200 |
| `GET`, `POST`, `DELETE` | `/api/v1/admin/integrations/{product}/{provider}/testers[/{id}]` | `SUPER_ADMIN` | inscription d'un testeur (adresse normalisée, 409 `TESTER_EXISTS` si déjà inscrit, `TESTER_LIMIT` au-delà de 100 adresses pour l'éditeur) |
| `GET` | `/api/v1/admin/integrations/events?product=&provider=&orgId=&page=&size=` | `SUPER_ADMIN` | 200 : journal technique paginé, le plus récent d'abord (agence, membre, application, événement, détail court) ; 400 pour une application inconnue |

Les écritures de l'équipe Atlas sont notées au journal de la plateforme (`INTEGRATION_SUSPENDED`, `INTEGRATION_EARLY_ACCESS`, `INTEGRATION_TESTER_ADDED`, `INTEGRATION_TESTER_REMOVED`). Les routes actuelles `/api/v1/calendar/**` restent servies pendant la reprise, puis sont retirées.

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/integrations` (existant, refait) | Onglet « Mes connexions » | Cartes par groupe ; Relier, Reconnecter, Déconnecter ; date de dernière synchronisation |
| idem | Onglet « Agence » (`ADMIN`, `MANAGER` en lecture) | Applications autorisées, comptes d'agence, état des membres |
| idem | Cartes conservées | Mubawab, Avito (flux), WhatsApp (renvoi vers sa page) |
| `/plateforme/integrations` (`SUPER_ADMIN`) | Applications reliées | Pour toutes les agences : identifiants présents ou non, connexions ouvertes, Suspendre / Rouvrir (avec le nombre de connexions touchées), Réserver aux testeurs / Ouvrir à tous, testeurs, journal des connexions |

Chaque carte montre : le logo de l'application, une phrase sur ce qu'elle fait dans Atlas, l'état, le compte relié, et le cas échéant la mention « Accès anticipé » ou « Momentanément indisponible ». L'ancienne carte « Mon agenda » disparaît au profit des cartes Google Agenda et Outlook (SF-16).

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Connexion à reconnecter | Le membre | In-app et e-mail, une fois | Non (message de service) |
| Synchronisation en retard depuis 24 h | Le membre | In-app | Non |
| Application interdite par l'administrateur | Les membres connectés | In-app | Non |
| Connexion d'agence à reconnecter | Les `ADMIN` de l'agence | In-app et e-mail | Non |
| Connexion d'agence reliée par un membre parti (R-INT-02) | Les `ADMIN` de l'agence | In-app et e-mail, une fois | Non |

## 11. Conformité et sécurité

- **Données personnelles** : un compte relié contient des données de tiers (correspondants, invités, fichiers). Atlas ne garde que ce qui est rattaché à un dossier, un contact ou un rendez-vous de l'agence (R-INT-05). Finalité « synchronisation des outils de travail des membres » à ajouter à la déclaration CNDP (loi 09-08) avant l'ouverture de la vague B.
- **Information des personnes** : la politique de confidentialité et les CGV doivent décrire chaque application, les données lues et leur durée de conservation ; textes à faire relire par le juriste (J2).
- **Exigences des éditeurs** : politique d'utilisation des données des API Google (« Limited Use ») et conditions de Microsoft, HubSpot, Slack et Notion ; vérifications à mener selon la liste des démarches du plan (hors dépôt).
- **Accès anticipé chez Google** (hors dépôt) : tant que Google n'a pas vérifié Atlas, garder l'application Google « en production, non vérifiée » (100 utilisateurs au plus, R-INT-10) et non « en test » : en test, Google fait expirer les jetons de renouvellement au bout de 7 jours et chaque testeur devrait reconnecter chaque semaine.
- **Jetons** : chiffrés au repos avec la clé existante (`EncryptedStringConverter`), jamais renvoyés au navigateur, effacés à la déconnexion ou au départ du membre.
- **Isolation** : R-INT-09 ; une connexion d'une agence ne peut écrire que dans les objets de cette agence.
- **Journal** : EX-INT-014 ; conservé 12 mois.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-INT-001 | EX-INT-001 | Étant donné un agent d'une agence où Gmail et Slack sont autorisés, quand il ouvre Paramètres → Intégrations, alors il voit Gmail dans « E-mail » avec son état, et Slack dans « Messagerie d'équipe » avec l'état de l'agence. | Sans test |
| CA-INT-002 | EX-INT-004 | Étant donné un état émis il y a 11 minutes, quand l'éditeur renvoie vers Atlas, alors la connexion n'est pas créée et le message d'expiration s'affiche. | Testé (service) : `IntegrationConnectionServiceBackendE2ETest` |
| CA-INT-003 | EX-INT-005 | Étant donné une connexion enregistrée, quand on lit `GET /api/v1/integrations/catalog`, alors aucun champ ne contient de jeton. | Testé : `IntegrationControllerBackendE2ETest` |
| CA-INT-004 | EX-INT-007 | Étant donné un jeton de renouvellement refusé par l'éditeur (`invalid_grant`), quand le renouvellement est tenté, alors la connexion passe à `A_RECONNECTER` et une seule notification part. | Testé : `IntegrationTokenServiceTest` |
| CA-INT-005 | EX-INT-008 | Étant donné trois réponses 503 de l'éditeur, quand la synchronisation est retentée, alors la connexion reste `CONNECTEE`. | Testé : `IntegrationTokenServiceTest` |
| CA-INT-006 | EX-INT-010 | Étant donné un agent qui déconnecte Gmail en choisissant « Les effacer aussi », alors les e-mails importés par cette connexion disparaissent des dossiers et l'audit l'indique. | Testé : `MailBackendE2ETest.disconnectingKeepsTheEmailsUnlessAskedToEraseThem` (journal `PURGED` du socle) |
| CA-INT-007 | EX-INT-011 | Étant donné un agent désactivé, alors une heure plus tard il ne reste aucun jeton à son nom et ses e-mails rattachés sont toujours dans les dossiers. | Partiel (jetons effacés, rattrapage horaire) : `IntegrationConnectionServiceBackendE2ETest`, `IntegrationLeftMembersTest` ; e-mails avec SF-17 |
| CA-INT-008 | EX-INT-012 | Étant donné Drive interdit par l'administrateur, quand un agent demande `POST /connect` pour Drive, alors la réponse est 403. | Testé (service, 403) : `IntegrationConnectionServiceBackendE2ETest` |
| CA-INT-009 | EX-INT-013 | Étant donné un manager, quand il lit `/api/v1/integrations/members`, alors il voit l'état des connexions sans aucun objet de contenu. | Testé : `IntegrationControllerBackendE2ETest` |
| CA-INT-010 | EX-INT-015 | Étant donné Gmail en accès anticipé, quand un agent non inscrit comme testeur ouvre l'écran, alors la carte Gmail propose « Envoi seul » et pas la lecture. | Sans test |
| CA-INT-012 | EX-INT-006, EX-INT-007 | Étant donné une connexion sans renouvellement depuis 8 jours, quand le contrôle de nuit passe, alors son jeton est renouvelé ; si l'éditeur refuse ensuite le renouvellement, elle passe à `A_RECONNECTER` avec une seule notification. | Testé : `IntegrationMaintenanceBackendE2ETest`, `IntegrationTokenServiceTest` |
| CA-INT-013 | EX-INT-007 | Étant donné un jeton d'accès refusé par l'éditeur avant son échéance, quand le renouvellement réussit, alors l'appel est refait et la connexion reste `CONNECTEE`. | Testé : `IntegrationTokenServiceTest` |
| CA-INT-014 | R-INT-02 | Étant donné une connexion d'agence reliée par un administrateur qui quitte l'agence, alors elle reste `CONNECTEE` et les administrateurs sont prévenus une seule fois. | Testé : `IntegrationConnectionServiceBackendE2ETest` |
| CA-INT-015 | R-INT-10 | Étant donné 100 testeurs Google répartis entre l'agenda et Gmail, quand l'équipe Atlas en inscrit un 101e, alors la réponse est 409 `TESTER_LIMIT`. | Testé : `IntegrationControllerBackendE2ETest` |
| CA-INT-011 | EX-INT-017 | Étant donné deux agents de la même agence, quand l'un lit les connexions, alors il ne voit pas le compte relié de l'autre. | Testé (service) : `IntegrationConnectionServiceBackendE2ETest` |

## 13. Indicateurs

- Part des membres actifs avec au moins une application reliée, par application.
- Part des connexions en `A_RECONNECTER` depuis plus de 7 jours.
- Délai moyen entre la reconnexion demandée et la reconnexion faite.
- Erreurs par éditeur et par jour.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-INT-01 | Applications des vagues A, B et C, lecture complète de Gmail, Notion et Slack faits d'office | Décidé (plan des intégrations) | 2026-12-15 | Adel |
| D-INT-02 | Les intégrations sont-elles incluses dans tous les paliers, ou certaines réservées au palier Réseau ? | Toutes incluses dans tous les paliers, comme les autres fonctions ; `addon.integrations` actif par défaut (déjà le cas dans le code) | 2026-12-29 | Adel |
| D-INT-03 | Délai avant qu'une connexion « À reconnecter » soit effacée | 30 jours (R-INT-06, déjà le cas dans le code) | 2026-12-29 | Adel |
| D-INT-04 | Choix par défaut à la déconnexion | Garder ce qui est rattaché ; le membre peut cocher « Les effacer aussi » (EX-INT-010, déjà le cas dans le code) | 2026-12-29 | Adel |
| D-INT-05 | Le manager peut-il voir l'état des connexions des membres ? | Oui, sans le compte relié ni le contenu (EX-INT-013, déjà le cas dans le code) | 2026-12-29 | Adel |
