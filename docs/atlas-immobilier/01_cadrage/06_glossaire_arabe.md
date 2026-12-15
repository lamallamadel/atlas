# Glossaire arabe de la vitrine

> **Type** : Référence (termes retenus pour la traduction arabe)  
> **Statut** : En revue (à faire relire par une personne de langue maternelle arabe)  
> **Source de vérité** : Oui (choix de termes de la vitrine `/biz` en arabe)  
> **Responsable** : Adel  
> **Dernière vérification** : 2026-12-15, sur `master` au commit `fff4f00`  
> **Dépendances** :  
- `docs/atlas-immobilier/01_cadrage/03_glossaire.md` (termes français de référence)  
- `frontend/src/app/i18n/vitrine-messages.ar.ts` et `vitrine-ressources.ar.ts` (traductions)

## Principes

- Arabe standard moderne, lisible par un professionnel marocain ; pas de darija dans les textes de la vitrine.
- Le visiteur est vouvoyé au pluriel : impératifs en « ـوا » (اطلبوا، جرّبوا، اكتشفوا).
- Chiffres occidentaux (0-9), milliers groupés par un point (1.290), dates au calendrier marocain (14 دجنبر 2026).
- Restent en lettres latines : Atlas Immobilier, WhatsApp, Mubawab, Avito, Excel, CSV, CRM, les noms des paliers (Essentiel, Agence, Réseau) et MAD.
- Les libellés de l'application Pro (menus, boutons, chemins comme `Paramètres → Abonnement`) restent en français, puisque l'application n'est pas traduite : l'agent les retrouve tels quels à l'écran.
- Les flèches « → » des liens deviennent « ← ».
- Les pages légales restent en français tant que leur texte n'est pas validé ; une note en arabe le dit en haut de la page.

## Termes retenus

| Français | Arabe retenu | Écarté, et pourquoi |
|---|---|---|
| Agence | وكالة | |
| Agent | وكيل عقاري | « سمسار » : connoté, informel |
| Promoteur | منعش عقاري | « مطوّر عقاري » : terme du Machrek ; « منعش » est l'usage marocain |
| Propriétaire | مالك (pluriel ملاك) | |
| Mandat | تفويض | « وكالة » : confusion avec l'agence |
| Bourse aux mandats | سوق التفويضات | « بورصة » : évoque la bourse financière |
| Dossier | ملف | |
| Lead, prospect | عميل محتمل | |
| Pipeline | مسار الملفات | |
| Relance | متابعة, تذكير | selon le contexte : suivre un client, ou rappel daté |
| Rendez-vous, visite | موعد, زيارة | |
| Agenda | التقويم | « الأجندة » : emprunt, moins clair à l'écrit |
| Fonctions (du produit) | الميزات | « الوظائف » : se lit « emplois » |
| Intégrations | الربط بالأدوات | « التكاملات » : calque peu compris |
| Tableau de bord | لوحة التحكم | « لوحة القيادة » : sens automobile |
| Pilotage | التتبع والتقارير ; قيادة الوكالة | « القيادة » seul : trop vague |
| Palier, offre | باقة | |
| Hors taxes (HT) | دون احتساب الضرائب | |
| Démo | عرض توضيحي | |
| Essai gratuit | تجربة مجانية | |
| Gagné / perdu | ناجح / خاسر (ملف) | « رابح » : réservé à l'argent |
| Compromis, conditions suspensives | الوعد بالبيع, الشروط الواقفة | termes du droit marocain |
| Programme (neuf), lot | مشروع (سكني), وحدة | |
| Visite 3D | جولة افتراضية ثلاثية الأبعاد | le portail dit encore « زيارة ثلاثية الأبعاد » |
| Acompte | تسبيق | usage marocain |
| Formation à l'outil | التكوين على المنصة | |
| Cours CRM | دروس CRM | |
| Changer d'outil | تغيير الأداة | |
| Administrateur, Manager | المسؤول, المدير | |

## À faire relire

- Toute la traduction a été faite sans relecture par une personne de langue maternelle arabe.
- Termes à confirmer en priorité : سوق التفويضات, الميزات, الربط بالأدوات, التتبع والتقارير, عميل محتمل.
