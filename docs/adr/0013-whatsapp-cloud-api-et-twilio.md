# ADR 0013 : Messagerie : WhatsApp Cloud API de Meta, SMS et appels par Twilio

## Status
Accepté (rétroactif). Décision prise pendant le développement, constatée dans le code et écrite le 2026-12-14 (vague 2 de la documentation).

## Contexte
Au Maroc, les clients répondent d'abord sur WhatsApp. Les codes à usage unique et les alertes doivent aussi passer quand WhatsApp n'est pas possible.

## Décision
- **WhatsApp** : API officielle de Meta (Cloud API), numéro et modèles approuvés par agence (`whatsapp_provider_config`, `whatsapp_template`), réponses reçues par webhook.
- **SMS et appels** : Twilio (`TwilioSmsProvider`, `TwilioVoiceClient`) ; AWS SNS existe comme autre fournisseur de SMS.
- Ordre pour les codes et alertes (proposition Q5 retenue le 2026-12-14) : WhatsApp d'abord, puis SMS.
- Tous les envois passent par la boîte d'envoi (ADR 0001), avec reprise et suivi des coûts WhatsApp.

## Conséquences
- Chaque agence doit faire approuver ses modèles par Meta : étape d'installation à accompagner.
- Coûts par message (Meta, Twilio) à suivre ; fenêtre de 24 heures de WhatsApp respectée par `whatsapp_session_window`.
- Les règles d'envoi (consentement, heures) relèvent de la loi 09-08 et de la politique de Meta.

## Références
`docs/whatsapp-test-setup.md`, `infra/prometheus/alerts.yml` (alertes de la messagerie sortante), ADR 0001
