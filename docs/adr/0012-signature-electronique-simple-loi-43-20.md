# ADR 0012 : Signature électronique simple des mandats (loi 43-20)

## Status
Accepté (rétroactif). Décision prise pendant le développement, constatée dans le code et écrite le 2026-12-14 (vague 2 de la documentation).

## Contexte
Le mandat entre un propriétaire et une agence doit être signé par les deux. Une signature qualifiée passe par un prestataire agréé, coûteux et long à intégrer ; la loi marocaine 43-20 reconnaît aussi la signature électronique simple, dont la valeur probante repose sur la preuve du consentement et de l'intégrité du document.

## Décision
- **Signature simple** au lancement : le propriétaire signe par un code reçu sur WhatsApp ou par SMS ; l'agence signe par un consentement explicite dans son espace.
- Le document est figé (empreinte SHA-256 avant et après signature) et classé dans le dossier de l'agence ; chaque signature garde méthode, canal du code, empreinte, adresse IP et texte du consentement (`mandate_signature`).
- Une interface `ExternalSignatureProvider` est prête pour un prestataire externe, non branchée.
- La signature en ligne reste bloquée en production tant que le modèle de mandat n'est pas validé par un juriste (`ATLAS_MANDATE_TEMPLATE_VALIDATED`) et que l'agence n'a pas le module `addon.esign`.

## Conséquences
- Pas de coût de prestataire au lancement.
- Valeur probante à confirmer par le juriste (encore à trouver au 2026-12-14) : c'est le verrou du lancement de la signature en ligne.
- Passer plus tard à une signature avancée ou qualifiée ne change pas le modèle de données.

## Références
PR #124, `backend/.../mandate`, `backend/.../esign`, `02_fonctionnel/specs/SF-06_proprietaire_bourse_mandats.md`
