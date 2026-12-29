/**
 * Documentation publique de l'API d'Atlas Immobilier (SF-20, lot 3.5, EX-API-016), en français.
 * Règle : rien que le code ne fasse. Chaque route décrite ici existe dans
 * `publicapi/PublicApiLeadController` ou `controller/PublicApiV1Controller`, chaque événement dans
 * `publicapi/ApiEvent`. Une route ou un champ qui change doit changer ici aussi. Les portées
 * d'application suivent `@RequiresOAuthScope` et `oauthapps/OAuthScope` (SF-28).
 */
export interface ApiRoute {
  method: 'GET' | 'POST' | 'DELETE';
  path: string;
  /** Ce que la clé doit pouvoir faire. */
  scope: 'Lecture' | 'Création';
  /** Portée qu'une application (OAuth, SF-28) doit avoir reçue pour cette route. */
  oauth: string;
  summary: string;
  details: string[];
  request?: string;
  response: string;
}

export interface ApiEventDoc {
  name: string;
  when: string;
  data: string;
}

export const API_ERRORS: { code: string; meaning: string }[] = [
  { code: '400', meaning: 'Paramètre manquant ou invalide. Le message commence par un code, par exemple CONTACT_REQUIRED.' },
  { code: '401', meaning: 'Clé absente, inconnue, révoquée ou expirée (en-tête X-API-Key) ; ou jeton d’application expiré, d’une application supprimée, ou d’une autorisation retirée (OAUTH_GRANT_REVOKED).' },
  { code: '402', meaning: 'L’abonnement de l’agence est en lecture seule : les lectures marchent, les créations sont refusées.' },
  { code: '403', meaning: 'La clé ne peut que lire (API_SCOPE_REQUIRED), l’application n’a pas reçu la portée de la route (OAUTH_SCOPE_REQUIRED), l’administrateur ne permet pas l’application aux membres (OAUTH_APP_NOT_ALLOWED), ou le module API publique est coupé pour l’agence.' },
  { code: '404', meaning: 'Introuvable dans l’agence de la clé. Un objet d’une autre agence répond toujours 404.' },
  { code: '409', meaning: 'Clé d’idempotence déjà utilisée pour un autre contenu, ou limite d’abonnements atteinte.' },
  { code: '429', meaning: 'Limite de requêtes par minute atteinte : attendez le nombre de secondes donné par Retry-After.' },
];

export const API_ROUTES: ApiRoute[] = [
  {
    method: 'POST',
    path: '/leads',
    oauth: 'dossiers.write',
    scope: 'Création',
    summary: 'Créer un lead',
    details: [
      'Il faut un nom (name) et un téléphone (phone) ou un e-mail (email). La source (source) est libre, « API » par défaut ; annonceId, message et consent sont facultatifs.',
      'Réponse 201 : un dossier « Nouveau » est créé, attribué selon les règles de l’agence, et le client reçoit l’accusé de réception de l’agence s’il est activé.',
      'Réponse 200 : un dossier ouvert de l’agence a déjà ce téléphone ou cet e-mail. Aucun doublon n’est créé : la demande est ajoutée à ce dossier comme une note.',
      'En-tête Idempotency-Key conseillé : renvoyé dans les 24 heures avec le même contenu, il donne la même réponse sans rien créer de plus.',
      'Un consentement n’est enregistré qu’avec sa preuve : le texte vu par le contact (text) et sa date (grantedAt). marketing: true ajoute la prospection.',
    ],
    request: `curl -X POST "$ATLAS/api/public/v1/leads" \\
  -H "X-API-Key: $CLE" \\
  -H "Idempotency-Key: formulaire-site-8841" \\
  -H "Content-Type: application/json" \\
  -d '{
    "name": "Salma Bennani",
    "phone": "+212612345678",
    "source": "Site de l’agence",
    "annonceId": 128,
    "message": "Je souhaite visiter samedi.",
    "consent": {
      "text": "J’accepte d’être recontactée par l’agence.",
      "grantedAt": "2026-12-22T10:30:00Z"
    }
  }'`,
    response: `201 Created
{ "dossierId": 4521, "created": true }`,
  },
  {
    method: 'POST',
    path: '/dossiers/{id}/notes',
    oauth: 'dossiers.write',
    scope: 'Création',
    summary: 'Ajouter une note à un dossier',
    details: ['La note est signée du nom de la clé dans l’historique du dossier (« Clé d’API « Site » »). 5 000 caractères au plus.'],
    request: `curl -X POST "$ATLAS/api/public/v1/dossiers/4521/notes" \\
  -H "X-API-Key: $CLE" -H "Content-Type: application/json" \\
  -d '{ "text": "Rappel demandé après 18 h." }'`,
    response: `201 Created
{ "id": 9932, "dossierId": 4521, "author": "Clé d’API « Site »" }`,
  },
  {
    method: 'GET',
    path: '/dossiers/search?phone=&email=',
    oauth: 'dossiers.read',
    scope: 'Lecture',
    summary: 'Chercher un dossier ouvert',
    details: ['Par téléphone ou par e-mail, tels qu’ils sont écrits dans le dossier. Dossiers ouverts seulement, du plus récent au plus ancien, 20 au plus.'],
    request: `curl "$ATLAS/api/public/v1/dossiers/search?phone=%2B212612345678" -H "X-API-Key: $CLE"`,
    response: `200 OK
[ { "id": 4521, "leadName": "Salma Bennani", "status": "NEW", ... } ]`,
  },
  {
    method: 'GET',
    path: '/dossiers et /dossiers/{id}',
    oauth: 'dossiers.read',
    scope: 'Lecture',
    summary: 'Lire les dossiers',
    details: ['Liste paginée (page, size) ou un dossier par son identifiant.'],
    request: `curl "$ATLAS/api/public/v1/dossiers/4521" -H "X-API-Key: $CLE"`,
    response: `200 OK
{ "id": 4521, "leadName": "Salma Bennani", "leadPhone": "+212612345678", "status": "NEW", ... }`,
  },
  {
    method: 'GET',
    path: '/annonces?updatedSince=&page=&size=',
    oauth: 'annonces.read',
    scope: 'Lecture',
    summary: 'Lire les annonces publiées',
    details: [
      'Seulement les annonces publiées de l’agence. Le point précis sur la carte n’est jamais donné : la ville et le quartier suffisent.',
      'Triées du plus ancien changement au plus récent. updatedSince (date ISO 8601) ne garde que ce qui a changé depuis : gardez la date du dernier élément lu pour reprendre là où vous vous êtes arrêté.',
      '20 par page par défaut, 100 au plus.',
    ],
    request: `curl "$ATLAS/api/public/v1/annonces?updatedSince=2026-12-01T00:00:00Z&size=50" -H "X-API-Key: $CLE"`,
    response: `200 OK
{
  "content": [ { "id": 128, "title": "Appartement Agdal", "type": "SALE", "price": 1250000,
                 "currency": "MAD", "city": "Rabat", "district": "Agdal", "photos": [ ... ],
                 "updatedAt": "2026-12-20T09:12:44" } ],
  "page": 0, "size": 50, "totalElements": 1, "totalPages": 1, "hasNext": false
}`,
  },
  {
    method: 'GET',
    path: '/appointments?updatedSince=&status=&page=&size=',
    oauth: 'appointments.read',
    scope: 'Lecture',
    summary: 'Lire les rendez-vous',
    details: ['Mêmes règles de tri et de pages que les annonces. status : SCHEDULED, CONFIRMED, COMPLETED, NO_SHOW (client absent), CANCELLED ou RESCHEDULED.'],
    request: `curl "$ATLAS/api/public/v1/appointments?status=SCHEDULED" -H "X-API-Key: $CLE"`,
    response: `200 OK
{ "content": [ { "id": 77, "dossierId": 4521, "annonceId": 128, "status": "SCHEDULED",
                 "startTime": "2026-12-27T10:00:00", "endTime": "2026-12-27T10:30:00", ... } ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1, "hasNext": false }`,
  },
  {
    method: 'POST',
    path: '/webhooks',
    oauth: 'webhooks.manage',
    scope: 'Lecture',
    summary: 'S’abonner à un événement',
    details: [
      'Atlas appellera l’adresse (url) à chaque événement choisi (event, voir plus bas). Une adresse du réseau interne est refusée.',
      'Le secret (secret) qui signe chaque envoi n’est donné que dans cette réponse : gardez-le.',
      'Une application ne s’abonne qu’aux événements de ce qu’elle peut lire : dossiers.read pour dossier.* et message.received, appointments.read pour appointment.*, annonces.read pour annonce.published (sinon 403 OAUTH_SCOPE_REQUIRED).',
      'Une clé en lecture seule suffit : un événement ne donne rien de plus que ce que la clé peut déjà lire. 100 abonnements par l’API au plus pour l’agence.',
    ],
    request: `curl -X POST "$ATLAS/api/public/v1/webhooks" \\
  -H "X-API-Key: $CLE" -H "Content-Type: application/json" \\
  -d '{ "url": "https://exemple.ma/atlas/hooks", "event": "dossier.created" }'`,
    response: `201 Created
{ "id": 31, "name": "dossier.created (Site)", "url": "https://exemple.ma/atlas/hooks",
  "event": "dossier.created", "status": "ACTIVE", "secret": "…" }`,
  },
  {
    method: 'GET',
    path: '/webhooks',
    oauth: 'webhooks.manage',
    scope: 'Lecture',
    summary: 'Lister ses abonnements',
    details: ['Les abonnements créés par l’API, sans leur secret. Ceux que l’administrateur a créés dans Paramètres → Accès API n’y figurent pas.'],
    response: `200 OK
[ { "id": 31, "event": "dossier.created", "status": "ACTIVE", ... } ]`,
  },
  {
    method: 'DELETE',
    path: '/webhooks/{id}',
    oauth: 'webhooks.manage',
    scope: 'Lecture',
    summary: 'Se désabonner',
    details: ['Seulement un abonnement créé par l’API.'],
    response: '204 No Content',
  },
];

export const API_EVENTS: ApiEventDoc[] = [
  { name: 'dossier.created', when: 'Un dossier est enregistré : écran, API, import, portail, WhatsApp ou e-mail.', data: '{ "dossierId": 4521, "status": "NEW", "statusCode": "CRM_NEW", "caseType": "CRM_LEAD_BUY", "source": "Site de l’agence", "annonceId": 128 }' },
  { name: 'dossier.status_changed', when: 'Le dossier change d’étape.', data: '{ "dossierId": 4521, "fromStatus": "NEW", "toStatus": "QUALIFIED", "statusCode": "CRM_QUALIFIED" }' },
  { name: 'appointment.scheduled', when: 'Un rendez-vous est créé.', data: '{ "appointmentId": 77, "dossierId": 4521, "status": "SCHEDULED", "startTime": "2026-12-27T10:00:00", "endTime": "2026-12-27T10:30:00", "assignedTo": "…" }' },
  { name: 'appointment.updated', when: 'Un rendez-vous est modifié (date, lieu, statut).', data: 'Mêmes champs que appointment.scheduled.' },
  { name: 'appointment.cancelled', when: 'Un rendez-vous est annulé ou supprimé.', data: 'Mêmes champs, status CANCELLED.' },
  { name: 'message.received', when: 'Un client écrit par WhatsApp ou par e-mail.', data: '{ "messageId": 812, "dossierId": 4521, "channel": "WHATSAPP" }' },
  { name: 'annonce.published', when: 'Une annonce de l’agence est publiée.', data: '{ "annonceId": 128, "title": "Appartement Agdal", "type": "SALE", "city": "Rabat", "price": 1250000 }' },
];

export const DELIVERY_EXAMPLE = `POST https://exemple.ma/atlas/hooks
Content-Type: application/json
X-Webhook-Event: dossier.created
X-Webhook-Delivery-Id: 50213
X-Webhook-Signature: <Base64 du HMAC-SHA256 du corps, avec le secret>

{
  "event": "dossier.created",
  "occurredAt": "2026-12-22T10:30:02",
  "data": { "dossierId": 4521, "status": "NEW", "source": "Site de l’agence", ... }
}`;

/** Portées qu'une application peut demander (SF-28) ; offline_access donne un jeton de renouvellement. */
export const OAUTH_SCOPES: { value: string; label: string }[] = [
  { value: 'dossiers.read', label: 'Lire et chercher les dossiers' },
  { value: 'dossiers.write', label: 'Créer des leads et ajouter des notes' },
  { value: 'annonces.read', label: 'Lire les annonces publiées' },
  { value: 'appointments.read', label: 'Lire les rendez-vous' },
  { value: 'webhooks.manage', label: 'S’abonner aux événements que ses autres portées permettent' },
  { value: 'offline_access', label: 'Rester connectée (jeton de renouvellement, 30 jours)' },
];

/**
 * Pas à pas d'une application privée (SF-28, EX-OAU-021) : une étape par carte, avec sa requête.
 * `$ISSUER` vaut l'adresse du serveur de connexion, `$CLIENT_ID` et `$SECRET` les identifiants
 * montrés une fois dans Paramètres → Applications.
 */
export const OAUTH_STEPS: { title: string; text: string; example: string }[] = [
  {
    title: '1. Envoyer le membre vers Atlas',
    text: 'Votre application crée un vérificateur PKCE (43 à 128 caractères au hasard) et son défi S256, puis ouvre cette adresse. L’adresse de retour doit être exactement l’une de celles déclarées ; state protège contre la falsification de requête.',
    example: `GET $ISSUER/protocol/openid-connect/auth
  ?response_type=code
  &client_id=$CLIENT_ID
  &redirect_uri=https://mon-outil.example.com/retour
  &scope=openid dossiers.read dossiers.write offline_access
  &state=<valeur au hasard>
  &code_challenge=<BASE64URL(SHA-256(vérificateur))>
  &code_challenge_method=S256`,
  },
  {
    title: '2. Échanger le code contre un jeton',
    text: 'Le membre se connecte, lit ce que l’application demande et l’accepte. Atlas renvoie vers l’adresse de retour avec code et state : vérifiez state, puis échangez le code dans la minute.',
    example: `curl -X POST "$ISSUER/protocol/openid-connect/token" \
  -u "$CLIENT_ID:$SECRET" \
  -d grant_type=authorization_code \
  -d code=<code reçu> \
  -d redirect_uri=https://mon-outil.example.com/retour \
  -d code_verifier=<vérificateur de l’étape 1>`,
  },
  {
    title: '3. Appeler l’API, puis renouveler le jeton',
    text: 'Le jeton d’accès vaut 15 minutes. Avec offline_access, le jeton de renouvellement en donne un nouveau sans redemander l’accord ; il ne sert qu’une fois, gardez le nouveau.',
    example: `curl "$ATLAS/api/public/v1/dossiers/search?phone=0612345678" \
  -H "Authorization: Bearer <jeton d’accès>"

curl -X POST "$ISSUER/protocol/openid-connect/token" \
  -u "$CLIENT_ID:$SECRET" \
  -d grant_type=refresh_token \
  -d refresh_token=<jeton de renouvellement>`,
  },
  {
    title: '4. Agir pour l’agence, sans membre',
    text: 'Si l’administrateur a ouvert l’accès pour l’agence, le serveur de l’application demande un jeton avec ses seuls identifiants. Ce jeton voit toute l’agence, avec les accès que l’administrateur a choisis pour elle.',
    example: `curl -X POST "$ISSUER/protocol/openid-connect/token" \
  -u "$CLIENT_ID:$SECRET" \
  -d grant_type=client_credentials`,
  },
];
