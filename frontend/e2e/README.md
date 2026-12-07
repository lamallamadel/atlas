# Tests Playwright : les parcours (lot T3)

Dix parcours de bout en bout, plus l'accessibilité du portail public. Chaque parcours se connecte
avec un compte de démo (`src/app/pages/login/demo-accounts.ts`), agit à l'écran comme un utilisateur,
confirme l'état par l'API et passe axe (WCAG 2.1 AA) en clair et en sombre.

| Fichier | Parcours |
|---|---|
| `00-portail-accessibilite` | portail, vitrine, connexion : axe + lien « Passer au contenu » (`@a11y`) |
| `01-agent-lead-gagne` | nouveau lead → appel noté → qualification → rendez-vous → gagné |
| `02-agent-perdu-gagnes-perdus` | perdu avec raison → *Gagnés et perdus* côté manager |
| `03-manager-reattribution-mes-dossiers` | attribution groupée, « chaque agent ne voit que ses dossiers » |
| `04-agent-annonce-publiee` | annonce créée, 3 photos, publiée, acheteurs compatibles (brain) |
| `05-visiteur-reserve-visite` | réservation de visite sur le portail → lead et rendez-vous |
| `06-proprietaire-mandat` | demande du propriétaire → proposition → acceptation signée par code → mandat |
| `07-agent-compromis` | compromis signé → conditions suspensives → brouillon dans les documents |
| `08-admin-abonnement-virement` | agence neuve : essai → offre → facture → virement marqué reçu |
| `09-agence-lecture-seule` | on lit ; chaque écriture refusée avec un seul avis, selon le rôle |
| `10-mobile-agent` | 390 px : barre du bas, dossier, appel, statut, menu « Plus » |

## Lancer

Il faut le backend avec la démo, le service brain et le frontend :

```powershell
# backend
cd backend
mvn -q package -DskipTests
java -jar (Get-ChildItem target\*.jar | Where-Object Name -notlike '*plain*' | Select-Object -First 1).FullName --spring.profiles.active=dev,e2e-h2-mock *> backend.log
# brain (autre terminal)
cd brain
pip install fastapi uvicorn pydantic pydantic-settings httpx
$env:API_KEY='change-me-in-production'; python -m uvicorn main:app --port 8000
# frontend (autre terminal) : proxy vers http://localhost:8080
cd frontend
npx ng serve --proxy-config <fichier proxy vers localhost:8080>
# parcours
$env:PARCOURS_BACKEND_LOG = "$PWD\..\backend\backend.log"   # codes à usage unique (parcours 6)
npm run e2e            # Chromium
npm run e2e:ui         # mode interactif
```

L'ordre des profils compte : `dev` apporte la démo, `e2e-h2-mock` (Flyway, jetons de démo, pas de
limite de débit, RIB fictif) l'emporte. En CI : `.github/workflows/frontend-e2e-tests.yml`.

## Règles

Voir la compétence « atlas-tests-ecrire » et le document « Atlas — stratégie de tests » :
sélecteurs par rôle et libellé réels ; pas de `if (await …isVisible())` ni de `.catch(() => false)` ;
l'écran d'abord, puis l'état relu par l'API ; `sansViolationAxe` sur chaque écran final ; chaque
parcours se rejoue sans nettoyage (noms horodatés, agence neuve).

## Ancienne suite (retirée)

Les 27 specs précédentes et leurs aides ont été retirées au lot T3. Lancées une dernière fois le
7 décembre 2026 contre la démo : 11 succès sur les 49 premiers tests, les autres échouaient sur des
sélecteurs de l'ancienne interface (`a[href="/dossiers"]`, `mat-*`) ou une connexion qui ne menait
plus à l'espace Pro. Quinze fichiers passaient par des branches `if (await …)` qui faisaient réussir
le test quand l'élément n'existait plus. Seule l'accessibilité du portail a été gardée (fichier 00).
Elles restent dans l'historique git.
