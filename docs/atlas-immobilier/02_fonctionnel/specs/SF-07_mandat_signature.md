# SF-07 Document et signature du mandat : un mandat signé en ligne, versé au dossier

> **Type** : AS-IS  
> **Statut** : Validé (décrit le code) ; signature en ligne bloquée en production jusqu'à la validation du modèle par un juriste  
> **Source de vérité** : Oui (document de mandat, signature électronique simple, signature papier déclarée)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-14, sur `master` au commit `7a93ba0`  
> **Dépendances** :  
- `docs/atlas-immobilier/02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md` (UC-P7, d'où vient le mandat)  
- `docs/adr/0012-signature-electronique-simple-loi-43-20.md` (choix de la signature simple)  
- `docs/adr/0013-whatsapp-cloud-api-et-twilio.md` (envoi du code)

Tiré de la spec 13 (UC-P7 étape 4, lot B, livré le 2026-12-13 par la PR #124).

## 1. En bref

Quand le propriétaire accepte une proposition, la plateforme crée le mandat et produit son document à partir d'un modèle. Le propriétaire signe avec un code reçu sur WhatsApp (SMS en secours), l'agent signe depuis son compte. À la seconde signature, le document signé et l'annexe des preuves vont dans le dossier de l'agence, le dossier passe « Mandat signé » et le mandat devient actif. Sans signature en ligne, l'agence déclare une signature papier.

## 2. Acteurs

| Acteur | Rôle technique | Ce qu'il fait ici |
|---|---|---|
| Propriétaire | `OWNER` | Lit le document, signe avec un code |
| Agent de l'agence mandatée | `PRO` | Lit le document, signe en cochant son consentement, ou déclare la signature papier |
| Juriste (à trouver) | aucun | Valide le texte du modèle |

## 3. Exigences

| ID | Exigence | État |
|---|---|---|
| EX-MAN-001 | Le document doit être généré depuis le modèle `MANDAT-2026-12-v1` avec les données du mandat, de la proposition acceptée, du bien et des deux parties ; une donnée absente reste « [à compléter] » | Livré |
| EX-MAN-002 | Le document doit être figé à sa première génération ; chaque partie approuve son empreinte SHA-256 | Livré |
| EX-MAN-003 | Le propriétaire doit signer avec un code à usage unique envoyé à son numéro vérifié, WhatsApp d'abord puis SMS (Q5) | Livré |
| EX-MAN-004 | L'agent doit signer depuis son compte en cochant un consentement dont le texte est conservé | Livré |
| EX-MAN-005 | Chaque signature doit enregistrer empreinte, heure, canal du code, adresse IP, navigateur et texte du consentement | Livré |
| EX-MAN-006 | À la seconde signature, le document signé et l'annexe des preuves doivent être versés au dossier de l'agence, le dossier passer « Mandat signé » et le mandat devenir actif | Livré |
| EX-MAN-007 | La signature en ligne doit être refusée (`TEMPLATE_NOT_VALIDATED`) tant que `atlas.mandate.document.template-validated` ne vaut pas `true` | Livré |
| EX-MAN-008 | La signature en ligne n'est offerte qu'aux agences qui ont le module `addon.esign` | Livré |
| EX-MAN-009 | La signature papier déclarée par l'agence doit rester possible dans tous les cas | Livré |
| EX-MAN-010 | Le document reprend le débiteur de la commission choisi par l'agence dans sa proposition : vendeur par défaut, acquéreur ou partagé à parts égales (Q8) | Livré |
| EX-MAN-011 | Une signature avancée ou qualifiée doit passer par un prestataire externe | À faire : interface `ExternalSignatureProvider` non branchée, prestataire à choisir |

## 4. Règles métier

| ID | Règle | Où |
|---|---|---|
| R-MAN-01 | Signature électronique simple (article 2 de la loi 43-20) : elle n'a pas la présomption de fiabilité d'une signature qualifiée | `MandateSignatureService` |
| R-MAN-02 | Les deux parties signent dans l'ordre qu'elles veulent | `MandateSignatureService` |
| R-MAN-03 | Un mandat non signé sous 7 jours est résilié (`NOT_SIGNED`) | `MandateLifecycleService` (tâche horaire) |
| R-MAN-04 | Le réglage de démonstration `atlas.mandate.signature.allow-unvalidated-template` permet de signer avec le modèle non validé ; il vaut `false` par défaut et ne doit pas être activé en production | `application.yml` |

## 5. API

| Méthode | Route | Qui |
|---|---|---|
| GET | `/api/v1/owner/mandates/{id}/document` | Propriétaire |
| GET, POST | `/api/v1/owner/mandates/{id}/signature`, `.../signature/start` | Propriétaire (demande du code, signature) |
| GET | `/api/v1/marketplace/mandates/{id}/document` | Agence |
| GET, POST | `/api/v1/marketplace/mandates/{id}/signature` | Agence |
| POST | `/api/v1/marketplace/mandates/{id}/signed` | Agence (signature papier déclarée) |

## 6. Écrans

`/proprietaire/mandats/:id` (propriétaire) ; `/pro/mandats` puis le mandat (agence).

## 7. Critères d'acceptation et tests

`MandateSignatureBackendE2ETest` (7 tests).

## 8. Questions ouvertes

- Validation du modèle par un juriste : bloquante pour la signature en ligne au lancement. Aucun juriste n'est encore choisi.
- Signature qualifiée : utile seulement si les agences la demandent ; prestataire agréé par la DGSSI à choisir.
