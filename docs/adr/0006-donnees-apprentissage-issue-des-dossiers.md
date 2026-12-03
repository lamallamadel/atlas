# ADR 0006 : Données d'apprentissage — issue des dossiers clos, variables à horizon fixe

## Status
Accepté (2026-12-02). Phase 0 du plan « transactions réussies » : fiabiliser la donnée avant tout
score, sans changement d'écran.

## Contexte

Atlas contient depuis longtemps un score de conversion appris (`PredictiveLeadScoringService`,
`ModelTrainingService`, `ml-service`). Vérifié le 2026-12-02 sur `feat/donnee` (`a49268fa`), il ne
pouvait pas apprendre ce qui fait gagner un dossier :

1. **Mauvaise cible.** L'entraînement comptait `QUALIFIED` comme une conversion, au même titre que
   `WON`, et tous les dossiers non clos comme des échecs.
2. **Variable aléatoire.** `market_activity_score = np.random.uniform(40, 60)` entrait dans
   l'entraînement (et valait 50 fixe à la prédiction).
3. **Colonnes décalées.** L'entraînement et la prédiction n'utilisaient ni les mêmes noms ni le même
   ordre (`engagement_rate` et `days_since_creation` inversés ; un score de réactivité à
   l'entraînement, des minutes à la prédiction).
4. **Fuite de l'issue.** Les messages, rendez-vous et l'âge étaient comptés sur toute la vie du
   dossier, clôture comprise : un dossier gagné a mécaniquement plus d'échanges.
5. **Résultat jamais enregistré.** `recordActualOutcome` n'était appelé que depuis un endpoint
   manuel.
6. **Service inatteignable.** `baseUrl(mlServiceUrl)` était lu dans le constructeur, avant
   l'injection de `@Value` (URL nulle) ; l'entraînement planifié ne parcourait que les organisations
   ayant déjà un modèle (donc aucune) ; `ml-service` n'était dans aucun docker-compose.
7. **Volume.** Un modèle par agence demande plusieurs centaines de dossiers clos ; aucune agence ne
   les a.

## Décision

1. **Une table `dossier_outcome`** (V172), une ligne par dossier clos : issue (`WON` / `LOST` lue
   sur la projection `DossierStatus`, ce qui couvre les workflows CRM, B2B et ceux publiés par les
   agences), raison codée, type de dossier, dates, variables et leur version. Écrite après
   validation de la transaction de clôture (`@TransactionalEventListener(AFTER_COMMIT)`,
   `REQUIRES_NEW`) : une erreur d'écriture ne bloque jamais un changement de statut. Un
   **rattrapage nocturne** écrit les issues manquantes (dossiers clos avant la mise en service,
   écritures manquées) et retire celles des dossiers rouverts. À la même occasion, la dernière
   prédiction du dossier reçoit son résultat réel.
2. **Variables à horizon fixe** (`learning/ConversionFeatures`, version `v2-h72`) : l'état du
   dossier 72 h après son arrivée — premier contact humain ou message sortant (le changement de
   statut n'en est pas un), messages entrants et sortants, rendez-vous créés, arrivée hors heures
   ouvrées, source, bourse aux mandats, type de dossier, bien, prix (log), photos. Rien de ce qui se
   passe après l'horizon n'y entre. Un dossier clos avant l'horizon est compté mais **n'est pas un
   exemple** (`learnable = false`) ; un dossier plus jeune que l'horizon **n'est pas prédit**.
   Une seule définition, en Java, pour l'entraînement et la prédiction ; les variables
   catégorielles sont des indicateurs nommés (`source:WEB`).
3. **`ml-service` ne lit plus la base.** Le backend lui envoie les exemples
   (`{features, label}`) ; le service aligne les colonnes **par nom**, stocke la liste et la version
   des variables avec le modèle et refuse (409) une prédiction d'une autre version.
4. **Un modèle commun à la plateforme** (`org_id = platform`), entraîné seulement quand le seuil est
   atteint : 300 exemples, dont 30 gagnés et 30 perdus au moins (configurable). L'entraînement
   reste désactivé par défaut (`ML_TRAINING_ENABLED=false`).
5. **Mesurer la donnée** : `GET /api/v1/learning/data-quality` (administrateur ou manager de
   l'agence), `GET /api/v1/admin/learning/data-quality` et `POST /api/v1/admin/learning/reconcile`
   (super-administrateur), jauges Prometheus `atlas_learning_closed_dossiers`,
   `atlas_learning_reason_coverage`, `atlas_learning_samples{outcome}`.

## Conséquences

- Aucun écran ne change ; aucun score n'est montré. Le modèle actuel, s'il en existe un entraîné
  avec l'ancien code, est refusé à la prédiction (pas de version de variables) : c'est voulu.
- Le volume d'exemples exploitables devient visible ; la part de dossiers clos avec une raison
  codée est le premier indicateur à suivre (les raisons alimentent la phase 1, « pourquoi on
  gagne »).
- Changer une variable ou l'horizon change la version : les issues existantes restent, mais ne sont
  plus des exemples de la nouvelle version tant que le rattrapage ne les a pas réécrites (à prévoir
  au moment du changement).
- Le modèle mélange les dossiers de toutes les agences. Les variables ne contiennent aucune donnée
  personnelle (comptes, délais, indicateurs) ; le modèle ne renvoie qu'une probabilité.
- Limites connues : le premier contact par téléphone n'est vu que s'il est noté dans Atlas ; les
  agences qui saisissent peu d'activités paraîtront lentes.

## Suite : phase 1, « Gagnés / perdus » (2026-12-02)

`WinLossService` lit `dossier_outcome` et `dossier_status_history` de l'agence, sans rien écrire :
taux de gain par source, par délai du premier contact (premier message sortant ou première action
humaine, hors changement de statut, avant la clôture) et par écart du prix au m² au repère (médiane
des annonces publiées comparables de la ville, l'annonce elle-même exclue, 3 références au moins) ;
durée médiane de chaque étape pour les gagnés et les perdus ; raisons. **Aucun taux ni aucune
médiane sous 5 dossiers.** Le repère est celui d'aujourd'hui, pas celui du jour de la vente : c'est
dit sous la page.

## Suite : phase 2, suggestions d'action (2026-12-02)

Trois règles, chacune justifiée par les dossiers clos de l'agence sur 12 mois (`NextActionService`) :
`LEAD_UNANSWERED` (nouveau dossier sans premier contact après 15 min, jusqu'à 7 jours),
`STAGE_STALLED` (temps à l'étape actuelle au-delà du 3e quartile des gagnés de l'agence, 5 gagnés au
moins, 1 jour au minimum) et `PRICE_ABOVE_REFERENCE` (écart au repère > 15 % quand le taux de gain
de ces dossiers, sur 5 au moins, est inférieur au taux moyen). Les constats sont recalculés au plus
une fois par heure et par agence.

Chaque déclenchement est une ligne de `next_action_signal` : ouverte tant que la situation dure,
résolue `CLEARED` quand elle change, `CLOSED` quand le dossier est clos sans qu'elle ait changé. Le
retour de l'agent (« C'est fait », « Pas pertinent ») masque la suggestion sans la résoudre : c'est
la situation du dossier qui fait foi.

**Observation par défaut** (`organization_settings.learning.nextActions = SHADOW`) : on mesure
avant de montrer. La mesure compare le taux de gain des dossiers clos selon que la situation a été
corrigée ou non. Ce n'est pas une preuve de causalité (les dossiers corrigés peuvent être ceux que
l'agent jugeait prometteurs) ; c'est l'indicateur qui décide de passer en affichage, pas une
garantie.

## Suite : phase 5, chances de conclure (2026-12-03)

Le modèle commun est branché dans le produit, avec trois garde-fous.

**Barrière de qualité** (`ml-service`, `quality_gate`). Un modèle entraîné n'est activé que s'il
fait mieux que la moyenne donnée à tous les dossiers, sur les dossiers mis de côté pour le contrôle :
AUC ≥ 0,65 (`ML_MIN_AUC`) et score de compétence de Brier ≥ 5 % (`ML_MIN_BRIER_SKILL`, Brier du
modèle comparé à celui du taux de gain de l'entraînement). Sinon la version est enregistrée
(`status = rejected`, `MLModelVersion.isActive = false`, raisons dans `notes`) et le modèle en
service reste en place. La forêt aléatoire est calibrée (sigmoïde, validation croisée en 5 plis) :
« 30 % » veut dire environ 3 dossiers sur 10 gagnés ; la courbe de fiabilité (5 tranches) est
gardée avec les métriques.

**Explication honnête.** Ce qui pèse pour un dossier est l'écart de probabilité quand une variable
reprend sa valeur ordinaire (médiane de l'entraînement, gardée dans les métadonnées), et non plus
« valeur × importance globale ». Trois au plus, effet d'au moins 1 point. Les libellés sont écrits
côté Java (`ConversionScoreService.describe`) avec la valeur habituelle.

**Observation par défaut** (`organization_settings.learning.conversionScore = SHADOW`). Toutes les
heures, les dossiers ouverts de plus de 72 h (6 mois au plus) des agences non arrêtées sont notés par
le modèle actif (note renouvelée au bout de 24 h ou au changement de modèle). Quand le dossier est
clos, sa dernière note reçoit l'issue réelle (phase 0) : *Gagnés / perdus* → *Chances de conclure*
compare, par niveau annoncé, le taux de gain réel à la note moyenne, et le Brier des notes à celui
de la moyenne (aucun taux sous 5 dossiers clos). L'administrateur ou un manager passe en
*Affichées* quand la mesure le justifie : la fiche dossier montre alors « Chances de conclure »
(note sur 10, moyenne, ce qui pèse). Aucun pourcentage n'est inventé : sans modèle en service, en
observation, pour un dossier clos ou quand le service du modèle ne répond pas, la carte ne s'affiche
pas ou le dit. L'ancien « Score IA 85 % » codé en dur est retiré.

Module `module.conversion_score`. API : `GET /api/v1/dossiers/{id}/conversion-score`,
`GET /api/v1/learning/conversion-score/report`, `PUT /api/v1/learning/conversion-score/mode`.

## Suite : phase 6, parcours des dossiers (2026-12-03)

`JourneyService` suit une cohorte d'arrivée (dossiers créés sur la période, démos B2B exclues) dans
l'historique des statuts : chaque code d'arrivée est projeté sur l'étape commune de son parcours
(`DossierWorkflow.FunnelStep`, workflows publiés compris ; à défaut, la projection `DossierStatus`).
Le premier contact (premier message sortant ou première action humaine de contact) et le premier
rendez-vous complètent les étapes « contactés » et « visite ». Une étape atteinte vaut pour les
précédentes. Offre et compromis ne sont calculés que sur les dossiers dont le parcours les contient
(mandats), et masqués sous 5. La période précédente de même durée sert de point de comparaison ;
c'est une comparaison avant / après, pas une mesure causale : la page signale les cohortes encore
jeunes (moins de 30 jours) dont les étapes suivantes sont à venir.
