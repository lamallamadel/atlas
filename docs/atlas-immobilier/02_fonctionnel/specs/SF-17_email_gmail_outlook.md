# SF-17 E-mail Gmail et Outlook : chaque échange avec un client se retrouve dans son dossier

> **Type** : TO-BE  
> **Statut** : Brouillon. Lot 1 (lecture et rattachement) codé le 2026-12-29 : 10 exigences faites sur 16, 2 partielles ; coupé tant que `atlas.mail.enabled` n'est pas à `true` et jamais essayé contre les vrais Google et Microsoft (leurs clients OAuth ne sont pas créés). Lot 2 (envoi, pièces jointes vers les documents, mode envoi seul) et lot 3 (boîte de l'agence, e-mails des portails, notifications de l'éditeur) à faire. Lecture complète décidée par Adel le 2026-12-15. La lecture Gmail n'est ouverte qu'à des testeurs tant que Google n'a pas vérifié l'application et que l'audit de sécurité CASA n'est pas passé.  
> **Source de vérité** : Oui (lecture, envoi et rattachement des e-mails)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-29, sur `master` au commit `a55084a` plus la branche du lot 1  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-15_socle_integrations.md` (connexion, états, R-INT-05)  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-09_messagerie_whatsapp.md` (fil des messages du dossier)  
- `backend/.../entity/MessageEntity.java` (canal `EMAIL` déjà prévu), `service/EmailParserService.java` (lecture d'e-mails entrants, non branchée)

## 1. En bref

Les échanges avec les acquéreurs, les propriétaires et les notaires passent beaucoup par e-mail, depuis la boîte de l'agent. Aujourd'hui, ils restent hors d'Atlas : le dossier ne montre que WhatsApp, SMS et les notes. Cette spec relie la boîte Gmail ou Outlook de chaque membre :

- **Lecture** : les e-mails échangés avec un contact connu de l'agence sont rattachés à son dossier, avec leurs pièces jointes sur demande. Le reste de la boîte n'est pas gardé.
- **Envoi** : l'agent écrit depuis le dossier ; l'e-mail part de sa propre adresse et figure dans ses éléments envoyés.
- **Boîte de l'agence** (contact@…) : l'administrateur peut la relier pour que les demandes de nouveaux clients créent un dossier.

Tant que la vérification Google et l'audit ne sont pas obtenus, un **mode envoi seul** reste disponible pour tous : envoi depuis Atlas, et capture des réponses par une adresse en copie cachée propre à l'agence.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Agent, manager, administrateur | `PRO`, `MANAGER`, `ADMIN` | Relie sa boîte, écrit depuis le dossier, classe un e-mail non rattaché |
| Administrateur | `ADMIN` | Relie la boîte partagée de l'agence, règle la création de dossiers à partir des e-mails |
| Client et partenaires (notaire, banque) | aucun | Écrivent et reçoivent des e-mails |
| Équipe Atlas | `SUPER_ADMIN` | Inscrit les testeurs tant que l'application n'est pas vérifiée |

## 3. Périmètre

**Inclus :** Gmail (Google Workspace et comptes gmail.com) ; Outlook (Microsoft 365 et outlook.com) ; lecture des e-mails reçus et envoyés depuis la date de connexion et sur les 90 jours précédents ; rattachement aux dossiers ; pièces jointes ; envoi depuis le dossier avec modèles ; boîte partagée de l'agence ; mode envoi seul avec adresse de capture.

**Exclu :** autres messageries (IMAP générique, Yahoo) : à rediscuter selon la demande ; suivi d'ouverture des e-mails (pixel espion) : écarté ; envois en masse et campagnes : hors de cette spec ; suppression d'e-mails dans la boîte du membre : Atlas n'efface jamais rien chez l'éditeur.

## 4. Exigences et parcours

| ID | Exigence | État |
|---|---|---|
| EX-MEL-001 | Un membre doit pouvoir relier sa boîte Gmail ou Outlook avec les autorisations de lecture et d'envoi. | Fait (lot 1 : Gmail `gmail.readonly` et `gmail.send`, Outlook `Mail.Read` et `Mail.Send`, par le socle SF-15) |
| EX-MEL-002 | À la connexion, Atlas doit lire les 90 derniers jours puis suivre les nouveaux e-mails en continu (notification de l'éditeur, ou relève toutes les 5 minutes au plus). | Fait (lot 1 : 90 jours par passages de 100, puis relève toutes les 5 minutes ; notifications de l'éditeur au lot 3) |
| EX-MEL-003 | Un e-mail doit être rattaché au dossier dont un contact (demandeur ou partie prenante) a l'adresse de l'expéditeur ou d'un destinataire. | Fait (lot 1 : demandeur ou partie prenante d'un dossier ouvert ; un contact confidentiel n'est pas comparé) |
| EX-MEL-004 | Un e-mail dont le correspondant correspond à plusieurs dossiers ouverts doit être rattaché à tous, sauf si la conversation est déjà rattachée à un seul : il suit alors sa conversation. | Fait (lot 1) |
| EX-MEL-005 | Un e-mail sans correspondant connu ne doit pas être enregistré, sauf s'il répond à un e-mail envoyé depuis Atlas. | Fait (lot 1 : une réponse dans une conversation déjà rattachée est gardée ; les e-mails envoyés depuis Atlas arrivent au lot 2) |
| EX-MEL-006 | Le membre doit pouvoir rattacher à la main une conversation à un dossier depuis une recherche dans sa boîte, et retirer un e-mail d'un dossier. | Fait (lot 1 : recherche dans sa boîte, conversation entière rattachée ; un e-mail retiré n'est jamais remis) |
| EX-MEL-007 | Le membre doit pouvoir déclarer des adresses ou des domaines « privés » (médecin, famille, banque personnelle) dont aucun e-mail n'est jamais rattaché. | Fait (lot 1 : vaut pour les e-mails lus ensuite ; ceux déjà rattachés restent) |
| EX-MEL-008 | Les pièces jointes doivent être listées sur l'e-mail ; le membre peut en ajouter une aux documents du dossier en un clic. Elles ne sont pas copiées automatiquement. | Partiel (lot 1 : pièces jointes listées sur l'e-mail ; ajout aux documents du dossier au lot 2) |
| EX-MEL-009 | Depuis un dossier, le membre doit pouvoir écrire un e-mail au client, avec un modèle et des pièces jointes du dossier ; l'e-mail part de sa propre adresse, en réponse à la conversation en cours si elle existe. | À faire (lot 2) |
| EX-MEL-010 | Le fil du dossier doit montrer les e-mails avec WhatsApp, SMS et notes, dans l'ordre chronologique, avec l'expéditeur, l'objet et un aperçu. | Fait (lot 1 : vue « E-mails » des échanges, « Tous les canaux » et chronologie ; texte seul) |
| EX-MEL-011 | Un e-mail rattaché à un dossier doit être visible des membres qui ont accès au dossier ; la boîte elle-même ne doit rester visible que de son propriétaire. | Fait (lot 1) |
| EX-MEL-012 | L'administrateur doit pouvoir relier la boîte partagée de l'agence ; un e-mail d'un expéditeur inconnu reçu sur cette boîte crée un dossier « Nouveau » avec la source `EMAIL`, si l'administrateur l'a activé. | À faire (lot 3) |
| EX-MEL-013 | Les e-mails de demande envoyés par les portails (Mubawab, Avito, autres) à la boîte de l'agence doivent créer un dossier avec le nom, le téléphone et l'annonce extraits, sans doublon avec le flux du portail. | À faire (lot 3, à confirmer, D-MEL-04) |
| EX-MEL-014 | Tant que l'application n'est pas vérifiée par Google, la lecture Gmail ne doit être proposée qu'aux testeurs ; les autres membres ont le mode envoi seul (EX-MEL-015). | Partiel (lot 1 : Gmail en accès anticipé par V263, testeurs seulement ; le mode envoi seul pour les autres vient au lot 2) |
| EX-MEL-015 | En mode envoi seul, l'e-mail part de la boîte du membre (autorisation d'envoi seule) avec en copie cachée l'adresse de capture de l'agence ; les réponses que le client envoie en gardant cette copie sont rattachées au dossier. | À faire (lot 2) |
| EX-MEL-016 | À la déconnexion, le membre choisit de garder ou d'effacer les e-mails rattachés (SF-15, EX-INT-010). | Fait (lot 1 : « Les garder » par défaut, « Les effacer aussi » retire ce que la boîte a lu) |

### UC-MEL1 — Un agent relie Gmail et retrouve ses échanges dans les dossiers

- **Déclencheur :** l'agent choisit « Relier » sur la carte Gmail.
- **Préconditions :** l'agent est testeur ou l'application est vérifiée (EX-MEL-014).
- **Scénario nominal :** 1. Atlas explique : « Atlas lit vos e-mails pour retrouver ceux échangés avec vos clients et les ranger dans leurs dossiers. Les autres ne sont pas gardés. » 2. L'agent consent chez Google. 3. La lecture des 90 derniers jours démarre ; un bandeau indique la progression. 4. Chaque e-mail échangé avec un contact connu apparaît dans le fil du dossier.
- **Variantes et erreurs :** boîte très volumineuse : la lecture initiale est étalée pour respecter les limites de Google ; la carte affiche « Lecture en cours : 60 % ».
- **Exigences :** EX-MEL-001 à 005, 010, 011.

### UC-MEL2 — Un agent écrit au client depuis le dossier

- **Déclencheur :** « Écrire un e-mail » dans le dossier.
- **Scénario nominal :** 1. Le destinataire est prérempli avec l'adresse du client. 2. L'agent choisit un modèle, joint un document du dossier, envoie. 3. L'e-mail part de sa boîte et apparaît dans le fil du dossier et dans ses éléments envoyés.
- **Variantes et erreurs :** boîte « À reconnecter » : « Votre boîte doit être reconnectée avant d'envoyer. » et le bouton ; le texte saisi est gardé. Envoi refusé par l'éditeur (quota quotidien de Google atteint) : « Google refuse l'envoi pour aujourd'hui. Réessayez demain ou envoyez depuis Gmail. »
- **Exigences :** EX-MEL-009, 015.

### UC-MEL3 — La boîte de l'agence reçoit une demande

- **Déclencheur :** un prospect écrit à contact@agence.ma.
- **Préconditions :** boîte d'agence reliée ; création de dossiers activée.
- **Scénario nominal :** un dossier « Nouveau » est créé avec la source `EMAIL`, l'adresse et le nom de l'expéditeur ; il suit les règles d'attribution de l'agence ; l'e-mail est dans son fil.
- **Variantes et erreurs :** expéditeur déjà connu : l'e-mail est rattaché à son dossier, aucun nouveau dossier. Message automatique (réponse d'absence, notification de service) : ignoré (R-MEL-05).
- **Exigences :** EX-MEL-012, 013.

## 5. Règles métier

| ID | Règle | Où elle est appliquée |
|---|---|---|
| R-MEL-01 | Seuls les e-mails échangés avec un contact de l'agence, ou les réponses à un e-mail envoyé depuis Atlas, sont enregistrés (application de R-INT-05). | Synchronisation e-mail |
| R-MEL-02 | Les adresses et domaines privés du membre (EX-MEL-007) et les e-mails marqués confidentiels par l'éditeur ne sont jamais rattachés. | Synchronisation e-mail |
| R-MEL-03 | Atlas n'efface, ne déplace et ne marque comme lu aucun e-mail dans la boîte du membre. | Fournisseurs Google et Microsoft |
| R-MEL-04 | Une conversation suit le dossier auquel elle a été rattachée en premier, sauf rattachement manuel. | Synchronisation e-mail |
| R-MEL-05 | Les e-mails automatiques (en-têtes `Auto-Submitted`, `Precedence: bulk`, adresses `no-reply`) ne créent jamais de dossier. | Boîte d'agence |
| R-MEL-06 | Un contact présent dans plusieurs agences n'est rattaché qu'aux dossiers de l'agence du membre (R-INT-09). | Synchronisation e-mail |
| R-MEL-07 | Les pièces jointes ne sont copiées dans Atlas que sur l'action d'un membre, dans la limite de taille des documents du dossier. | Fil du dossier |

## 6. Modèle de données

Réutiliser `message` (canal `EMAIL`, champs `subject`, `from_address`, `to_address`, `html_content`, `text_content`, `attachments_json`, `provider_message_id`). À ajouter : `thread_id` de l'éditeur, `connection_id`, `cc`, liste des dossiers rattachés (table `message_dossier` si un e-mail touche plusieurs dossiers), `capture_address` par agence pour le mode envoi seul, `integration_private_sender` (adresses et domaines privés par membre).

**Codé au lot 1 (V263), avec la table de liaison (D-MEL-06) et la colonne `dossier_id` facultative (D-MEL-10), décidés par Adel le 2026-12-29 :**

- Une seule ligne `message` par e-mail dans l'agence, de clé `mail_key` (Message-ID, sinon l'identifiant de l'éditeur ; `uk_message_mail_key (org_id, mail_key)`). Un e-mail reçu par deux membres n'est donc gardé qu'une fois.
- Les dossiers d'un e-mail sont seulement dans `message_dossier (org_id, message_id, dossier_id, attached_by)` : un rang par dossier ; `uk_message_dossier (message_id, dossier_id)`. `attached_by` : membre qui l'a rattaché à la main (EX-MEL-006), vide pour la synchronisation.
- `message.dossier_id` devient facultative et reste vide pour ces e-mails (`ck_message_dossier_or_mail` : un message sans dossier est forcément un e-mail de boîte reliée). WhatsApp, SMS et les autres messages gardent leur dossier, sans changement.
- Colonnes ajoutées à `message` : `connection_id` (boîte qui l'a lu en premier, vide une fois la connexion effacée), `thread_id`, `mail_key`, `cc_address` ; `to_address` passe à 2 000 caractères.
- `html_content` n'est pas rempli : seul le texte est gardé et affiché (§ 11), le HTML est ramené à du texte à la lecture.
- `integration_private_sender (org_id, user_id, address)` : adresse complète ou domaine, en minuscules.
- `mail_dossier_removal (org_id, dossier_id, mail_key)` : e-mail retiré d'un dossier par un membre ; seule la clé est gardée.

Ce que cela donne :

- **Effacer un dossier** (aucun écran ne le fait, il est archivé) n'efface que ses rattachements ; l'e-mail reste, dans ses autres dossiers ou sans dossier (règle d'Adel du 2026-12-29 : « supprission des dossiers ne supprime aucun mail de la boite ni les messages »). Rien n'est jamais effacé dans la boîte du membre (R-MEL-03).
- **Archivage** : un dossier archivé ne montre plus ses e-mails ; ils restent lisibles dans les autres dossiers où ils sont rattachés.
- **« Mes dossiers »** : les droits sont ceux du dossier ouvert.
- **« Tous les canaux » et chronologie** : la page du dossier y met les e-mails lus par leurs rattachements. La liste générale `GET /api/v1/messages` ne les montre plus, et un e-mail ne se lit ni ne s'efface par son seul identifiant (`/api/v1/messages/{id}` répond 404).
- **Retirer un e-mail d'un dossier** n'enlève que ce rattachement ; retiré de son dernier dossier, il reste gardé dans Atlas, sans dossier, et peut être rattaché de nouveau à la main (Adel, 2026-12-29, D-MEL-09).
- **« Les effacer aussi » à la déconnexion** efface les e-mails que cette boîte a lus en premier, avec leurs rattachements, même si un collègue les avait reçus aussi (D-MEL-09).

## 7. Rôles et droits

| Action | ADMIN | MANAGER | AGENT (`PRO`) | OWNER | Visiteur |
|---|---|---|---|---|---|
| Relier sa boîte | Oui | Oui | Oui | Non | Non |
| Voir les e-mails d'un dossier | Selon l'accès au dossier | Selon l'accès au dossier | Selon l'accès au dossier | Non | Non |
| Écrire depuis un dossier | Oui | Oui | Oui, sur ses dossiers | Non | Non |
| Relier la boîte de l'agence, régler la création de dossiers | Oui | Non | Non | Non | Non |
| Retirer un e-mail d'un dossier | Oui | Oui | Celui qui l'a rattaché | Non | Non |

## 8. API

Codé au lot 1 : `GET /api/v1/dossiers/{id}/emails`, `POST /api/v1/dossiers/{id}/emails/attach` (`{connectionId, threadId}`, une conversation de sa boîte), `DELETE /api/v1/emails/{id}/dossiers/{dossierId}`, `GET /api/v1/integrations/mail/search?q=&dossierId=` (sa boîte seulement, rien n'est gardé), `GET /api/v1/integrations/mail/mailboxes` (avancement de la lecture), `GET`/`PUT /api/v1/integrations/mail/private-senders`. Un dossier hors des droits du membre répond 404, comme le reste des dossiers.

Proposition pour la suite : `POST /api/v1/dossiers/{id}/emails` (envoi), `POST /api/v1/emails/{id}/attachments/{n}/to-documents`, `GET`/`PUT /api/v1/integrations/mail/private-senders`, `PUT /api/v1/integrations/mail/org-settings` (`ADMIN`). Réception des notifications de l'éditeur : `POST /api/v1/portal/integrations/google/push`, `POST /api/v1/portal/integrations/microsoft/notifications` (signature vérifiée).

## 9. Écrans

| Route Angular | Écran | Ce qu'on y fait |
|---|---|---|
| `/pro/parametres/integrations` | Cartes Gmail et Outlook | Relier, adresses privées, état de la lecture |
| Fiche du dossier (existant) | Fil des échanges | Lire les e-mails, ajouter une pièce jointe aux documents, répondre |
| Fiche du dossier | Rédaction d'un e-mail | Modèle, pièces jointes, envoi |
| `/pro/parametres/integrations` onglet Agence | Boîte de l'agence | Relier, activer la création de dossiers |

## 10. Notifications

| Événement | Destinataire | Canal | Consentement requis |
|---|---|---|---|
| Nouvel e-mail d'un client sur un dossier | Agent assigné | In-app | Non |
| Dossier créé depuis la boîte de l'agence | Selon les règles d'attribution | In-app | Non |

## 11. Conformité et sécurité

- **Google** : la lecture de Gmail est une autorisation dite « restreinte ». Elle exige la vérification de l'application et un audit de sécurité annuel par un auditeur agréé (CASA). Sans les deux, Google limite l'accès à 100 comptes inscrits comme testeurs. Démarches dans la liste du plan des intégrations, à lancer dès le choix du domaine.
- **Microsoft** : vérification de l'éditeur (compte partenaire Microsoft) pour éviter l'avertissement « éditeur non vérifié » et le blocage par certains administrateurs.
- **Loi 09-08** : seuls les échanges avec des contacts de l'agence sont gardés (R-MEL-01), les adresses privées sont exclues (R-MEL-02) ; finalité à déclarer à la CNDP avec SF-15 ; durée de conservation des e-mails alignée sur celle du dossier.
- **Sécurité** : contenu HTML des e-mails nettoyé avant affichage (scripts, images distantes bloquées par défaut) ; pièces jointes analysées comme les autres documents ; adresse de capture difficile à deviner et propre à l'agence.

## 12. Critères d'acceptation

| ID | Exigence | Critère | Test |
|---|---|---|---|
| CA-MEL-001 | EX-MEL-003 | Étant donné un dossier dont le demandeur a l'adresse `a@client.ma`, quand l'agent reçoit un e-mail de `a@client.ma`, alors il apparaît dans le fil de ce dossier. | Testé : `MailBackendE2ETest.initialReadKeepsOnlyClientEmailsAndNeverWritesAtGoogle` |
| CA-MEL-002 | EX-MEL-005 | Étant donné un e-mail d'une adresse inconnue de l'agence, alors aucune ligne n'est enregistrée. | Testé : `MailBackendE2ETest.initialReadKeepsOnlyClientEmailsAndNeverWritesAtGoogle` |
| CA-MEL-003 | EX-MEL-007 | Étant donné le domaine `clinique.ma` déclaré privé, quand un e-mail en arrive d'un contact aussi présent dans un dossier, alors il n'est pas rattaché. | Testé : `MailBackendE2ETest.aPrivateDomainIsNeverAttached` |
| CA-MEL-004 | EX-MEL-009 | Étant donné un agent relié à Gmail, quand il envoie depuis le dossier, alors l'appel d'envoi part avec son compte et l'e-mail figure dans le fil. | Sans test |
| CA-MEL-005 | EX-MEL-011 | Étant donné un agent sans accès à un dossier, quand il lit ses e-mails, alors la réponse est 403. | Testé (404, la règle des dossiers) : `MailBackendE2ETest.aMemberWithoutAccessToTheDossierGets404` |
| CA-MEL-006 | EX-MEL-012, R-MEL-05 | Étant donné la boîte d'agence reliée, quand une réponse d'absence arrive d'un inconnu, alors aucun dossier n'est créé. | Sans test |
| CA-MEL-007 | EX-MEL-014 | Étant donné un agent non testeur, quand il ouvre la carte Gmail, alors seule l'option « Envoi seul » est proposée. | Partiel (lecture refusée au non-testeur ; l'option « Envoi seul » vient au lot 2) : `MailBackendE2ETest.gmailReadingIsOfferedOnlyToTestersUntilGoogleVerifiesIt` |
| CA-MEL-008 | EX-MEL-015 | Étant donné une réponse du client qui garde l'adresse de capture en copie, alors elle est rattachée au dossier d'origine. | Sans test |
| CA-MEL-009 | R-MEL-03 | Après une synchronisation complète, aucun appel de modification ou de suppression n'a été fait vers l'éditeur. | Testé (Gmail et Outlook) : `MailBackendE2ETest`, `MailConnectorsTest` |

## 13. Indicateurs

Part des agents reliés ; e-mails rattachés par dossier actif ; part des e-mails envoyés depuis Atlas ; dossiers créés depuis la boîte de l'agence.

## 14. Décisions et questions ouvertes

| ID | Question | Décision | Date | Par |
|---|---|---|---|---|
| D-MEL-01 | Lecture complète de Gmail et Outlook, avec l'audit annuel | Décidé | 2026-12-15 | Adel |
| D-MEL-02 | Profondeur de la lecture initiale | Proposition : 90 jours (codé ainsi au lot 1) | — | À décider |
| D-MEL-03 | Les e-mails d'un contact présent dans plusieurs dossiers vont-ils dans tous ? | Proposition : oui, sauf conversation déjà rattachée (EX-MEL-004) ; codé ainsi au lot 1, dossiers ouverts seulement | — | À décider |
| D-MEL-04 | Créer des dossiers à partir des e-mails des portails reçus sur la boîte de l'agence (EX-MEL-013) ? Il faut connaître les portails et leurs formats d'e-mail. | À confirmer | — | À décider |
| D-MEL-05 | Auditeur CASA et budget | À choisir | — | Adel |
| D-MEL-06 | Une ligne `message` par dossier touché, ou une table `message_dossier` (§ 6) ? | Table de liaison `message_dossier` | 2026-12-29 | Adel |
| D-MEL-07 | Une adresse ajoutée aux adresses privées retire-t-elle les e-mails déjà rattachés ? | Proposition : non, elle vaut pour la suite ; le membre retire à la main ceux qu'il veut (codé ainsi) | — | À décider |
| D-MEL-09 | Détails de la table de liaison : retrait du dernier dossier, « Les effacer aussi », effacement d'un dossier (§ 6) | Effacement d'un dossier : n'efface aucun e-mail. Retrait du dernier dossier : l'e-mail reste dans Atlas, sans dossier. « Les effacer aussi » (e-mails lus en premier par la boîte) : codé ainsi, à confirmer | 2026-12-29 (effacement, retrait) | Adel (effacement, retrait) |
| D-MEL-10 | `message.dossier_id` obligatoire avec un « premier dossier », ou facultative pour les e-mails ? | Colonne facultative, dossiers des e-mails dans `message_dossier` seulement | 2026-12-29 | Adel |
| D-MEL-11 | Proposition d'Adel (2026-12-29) : en effaçant un dossier pour de bon, l'utilisateur choisit quels messages garder et lesquels effacer avec lui (e-mails, WhatsApp, SMS) | À décider. Suggestion : avec la corbeille de SF-31 lot 2 ; tout est gardé par défaut, l'effacement se coche ; un message gardé reste sur la fiche du contact ; garder WhatsApp et SMS demande que leur `dossier_id` devienne facultatif aussi. D'ici là, WhatsApp et SMS suivent toujours le dossier effacé (V237) | — | Adel |
| D-MEL-08 | Lot 2 : à l'envoi depuis un dossier, l'agent peut-il écrire à une adresse qui n'est pas celle d'un contact du dossier ? | À décider avant le lot 2 | — | À décider |

## 15. Découpage en lots

| Lot | Contenu | État |
|---|---|---|
| 1 | Relier Gmail ou Outlook (lecture et envoi), lecture des 90 jours puis relève toutes les 5 minutes, rattachement aux dossiers (adresses, plusieurs dossiers, conversation suivie), adresses privées, recherche et rattachement à la main, retrait, vue « E-mails » du dossier, pièces jointes listées, avis à l'agent qui suit le dossier, garder ou effacer à la déconnexion, Gmail réservé aux testeurs (V263) | Codé le 2026-12-29 (EX-MEL-001 à 007, 010, 011, 016 ; 008 et 014 partiels) |
| 2 | Écrire depuis le dossier (modèles, pièces jointes du dossier, réponse dans la conversation, erreurs « à reconnecter » et quota), pièce jointe ajoutée aux documents du dossier, mode envoi seul et adresse de capture de l'agence | À faire (EX-MEL-008, 009, 014, 015) |
| 3 | Boîte partagée de l'agence et création de dossiers, e-mails des portails (D-MEL-04), notifications de l'éditeur (Gmail par Pub/Sub, Microsoft Graph par abonnement) au lieu de la relève | À faire (EX-MEL-012, 013) |

Limites connues du lot 1 : le mode confidentiel de Gmail n'est pas visible par l'API, seuls les e-mails Outlook marqués privés ou confidentiels sont écartés (R-MEL-02) ; une adresse rendue privée après coup ne retire pas les e-mails déjà rattachés (D-MEL-07).
