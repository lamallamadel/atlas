#!/usr/bin/env python3
"""Génère docs/atlas-immobilier/04_qa_prod/03_matrice_tracabilite.md.

Lit les exigences (lignes « | EX-… | … | État | ») des specs SF-*, puis rattache à chaque domaine
les tests qui le couvrent : classes de test backend, specs Vitest du frontend et parcours Playwright,
trouvés par motifs de nom et de chemin (table DOMAINES ci-dessous). Le rattachement se fait par
domaine, pas exigence par exigence : une exigence « Livrée » dans un domaine sans test est signalée.

Usage : python3 scripts/docs/generer_matrice_tracabilite.py [--check]
  --check : échoue si le fichier généré diffère de celui du dépôt.
"""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

RACINE = Path(__file__).resolve().parents[2]
SPECS = RACINE / "docs/atlas-immobilier/02_fonctionnel/specs"
SORTIE = RACINE / "docs/atlas-immobilier/04_qa_prod/03_matrice_tracabilite.md"
TESTS_BACK = RACINE / "backend/src/test/java/com/example/backend"
FRONT = RACINE / "frontend/src/app"
PARCOURS = RACINE / "frontend/e2e/parcours"

# Domaine : spec, préfixe d'exigence, motif des tests backend (chemin relatif au paquet de test),
# motif des specs Vitest (chemin relatif à frontend/src/app), numéros des parcours Playwright.
DOMAINES = [
    ("Dossiers et CRM de l'agence", None, None,
     r"(^|/)(dossier|workflow|invariants|activity|closing|visits|calls)/|Dossier|Transition|Workflow|PartiePrenante|Appointment|Timeline",
     r"dossier|workflow|pipeline|kanban|timeline|appointment", ["01", "02", "03", "07", "13", "15", "16", "17"]),
    ("Pipeline démo B2B", None, None, r"B2bDemo", r"b2b|demo-request", []),
    ("Portail public", "SF-01", "POR", r"(^|/)portal/|Portal|Portail|PublicAnnonce|SearchBackend", r"pages/portail/", ["00", "05"]),
    ("Vitrine B2B", "SF-02", "VIT", r"Vitrine|DemoRequest", r"pages/(vitrine|biz)/", []),
    ("Publication des annonces", "SF-05", "ANN", r"(^|/)(annonce|listingimport)/|Annonce|Listing", r"annonce|listing", ["04"]),
    ("Propriétaire et bourse aux mandats", "SF-06", None, r"(^|/)owner/|Owner|MandateMarketplace|MandateFollowUp|AgencyDirectory|ContactMasker", r"proprietaire|owner|bourse|marketplace", ["06"]),
    ("Document et signature du mandat", "SF-07", "MAN", r"(^|/)(mandate|esign|document)/|MandateSignature|MandateDocument", r"mandat|mandate|esign", ["06", "07", "18"]),
    ("Modules, paliers et abonnement", "SF-08", None, r"(^|/)(billing|entitlement|messagequota)/|Entitlement|Billing|Subscription|AgencyStates", r"billing|subscription|abonnement|entitlement|tarif", ["08", "09"]),
    ("Messagerie WhatsApp et SMS", "SF-09", "MSG", r"(^|/)(messaging|messagequota)/|WhatsApp|Sms|Outbound|Outbox|Message", r"whatsapp|messag|sms|inbox", []),
    ("Assistants IA", "SF-10", "IA", r"(^|/)(brain|learning)/|Assistant|Clause|ConversionScore|NextAction|Scoring", r"assistant|copilot|brain|ai-", ["18"]),
    ("Coop Habitat", "SF-11", None, r"(^|/)coop/|Coop", r"coop", []),
    ("API publique et espace client", "SF-12", "API|ECL", r"(^|/)(developer|clientspace)/|ApiKey|PublicApi|ClientSpace|Webhook(Subscription|Delivery)", r"developer|api-key|client-space|espace-client", ["11"]),
    ("Marque blanche", "SF-13", "MB", r"(^|/)branding/|Branding|CustomDomain|BrandColors|AgencyBrand", r"brand|agency-theme|agency-domain|agency-info", []),
    ("Parrainage et affiliation", "SF-14", "PAR", r"(^|/)referral/|Referral|Parrainage", r"referral|parrainage|partenaire", []),
    ("Socle des intégrations", "SF-15", "INT", r"IntegrationConnection|IntegrationCatalog|IntegrationOAuth", r"integrations-settings", []),
    ("Agenda Google et Outlook", "SF-16", "AGD", r"(^|/)calendar/", r"calendar-sync|agenda-settings", []),
    ("E-mail Gmail et Outlook", "SF-17", "MEL", r"Gmail|OutlookMail|MailSync|MailIntegration", r"gmail|outlook-mail|mail-integration", []),
    ("Import des contacts", "SF-18", "CTC", r"ContactsImport|GoogleContacts|MicrosoftContacts", r"contacts-import", []),
    ("Fichiers Drive et OneDrive", "SF-19", "FIC", r"GoogleDrive|OneDrive|CloudFile", r"cloud-file|drive-picker", []),
    ("API publique ouverte, Zapier et Make", "SF-20", "API|ZAP", r"LeadApi|ApiIdempotency|Zapier|PublicWebhookSubscription", r"zapier", []),
    ("HubSpot", "SF-21", "HUB", r"HubSpot|Hubspot", r"hubspot", []),
    ("Google Sheets", "SF-22", "SHT", r"SheetFeed|GoogleSheets", r"sheet-feed", []),
    ("Slack et Teams", "SF-23", "COL", r"Slack|TeamsNotifier|ChatRoute", r"slack|chat-route", []),
    ("Notion", "SF-24", "NTN", r"Notion", r"notion", []),
    ("Comptabilité de l'agence", "SF-25", "CPT", r"(^|/)accounting/|Accounting|FeeInvoice|BillingParty", r"accounting|comptab|fee-invoice", []),
    ("Isolation des agences et sécurité", None, None, r"(^|/)security/|TenantIsolation|Security|RateLimit|CrossTenant", r"guard|interceptor|auth", ["09"]),
]

EX_LIGNE = re.compile(r"^\|\s*(EX-[A-Z]+-\d{3})\s*\|(.*)\|\s*([^|]*?)\s*\|\s*$")


def commit() -> str:
    try:
        return subprocess.check_output(["git", "rev-parse", "--short=8", "HEAD"], cwd=RACINE, text=True).strip()
    except Exception:
        return "inconnu"


def exigences(spec: str | None) -> list[tuple[str, str]]:
    if not spec:
        return []
    fichiers = sorted(SPECS.glob(f"{spec}_*.md"))
    res = []
    for f in fichiers:
        for ligne in f.read_text(encoding="utf-8").splitlines():
            m = EX_LIGNE.match(ligne)
            if m:
                etat = m.group(3).strip()
                res.append((m.group(1), etat))
    return res


def etat_court(etat: str) -> str:
    e = etat.lower()
    if e.startswith("livré") or e.startswith("livre"):
        return "Livré" if ("sauf" not in e and "reste" not in e) else "Partiel"
    if "partiel" in e:
        return "Partiel"
    if "à faire" in e or "a faire" in e or "non " in e[:5]:
        return "À faire"
    if "masqu" in e or "won't" in e:
        return "Masqué"
    return "Voir spec"


def tests_backend(motif: str) -> list[tuple[str, int]]:
    rx = re.compile(motif)
    res = []
    for f in sorted(TESTS_BACK.rglob("*Test.java")):
        rel = f.relative_to(TESTS_BACK).as_posix()
        if rx.search(rel):
            n = len(re.findall(r"@(Test|ParameterizedTest)\b", f.read_text(encoding="utf-8", errors="ignore")))
            res.append((f.stem, n))
    return res


def specs_front(motif: str) -> list[str]:
    rx = re.compile(motif, re.I)
    return sorted(f.name for f in FRONT.rglob("*.spec.ts") if rx.search(f.relative_to(FRONT).as_posix()))


def parcours(nums: list[str]) -> list[str]:
    noms = {f.name[:2]: f.stem for f in PARCOURS.glob("*.spec.ts")}
    return [noms[n] for n in nums if n in noms]


def generer() -> str:
    lignes = [
        "# Matrice de traçabilité : exigences, specs et tests",
        "",
        "> **Type** : Référence (générée)  ",
        "> **Statut** : Validé  ",
        "> **Source de vérité** : Oui, pour le rattachement des tests aux domaines  ",
        "> **Responsable** : Adel  ",
        f"> **Dernière vérification** : générée sur `master` au commit `{commit()}`  ",
        "> **Dépendances** :  ",
        "- `02_fonctionnel/01_exigences.md` (priorités), `02_fonctionnel/specs/` (exigences et états)  ",
        "- `02_criteres_acceptation.md` (critères reliés à un test précis)",
        "",
        "<!-- Fichier généré par scripts/docs/generer_matrice_tracabilite.py : ne pas modifier à la main. -->",
        "",
        "Cette matrice relie chaque domaine fonctionnel à ses exigences et aux tests qui le couvrent. "
        "Le rattachement se fait **par domaine**, à partir du nom et du chemin des tests : il montre où chercher "
        "et où il n'y a rien, il ne prouve pas qu'une exigence précise est testée. Les critères reliés à un test "
        "nommé sont dans `02_criteres_acceptation.md`.",
        "",
        "Pour la mettre à jour : `python3 scripts/docs/generer_matrice_tracabilite.py`.",
        "",
        "## 1. Vue d'ensemble",
        "",
        "| Domaine | Spec | Exigences (livrées / total) | Tests backend (classes, cas) | Specs Vitest | Parcours Playwright |",
        "|---|---|---|---|---|---|",
    ]
    details = []
    alertes = []
    for nom, spec, prefixe, motif_back, motif_front, nums in DOMAINES:
        ex = exigences(spec)
        if prefixe:
            rx = re.compile(rf"EX-({prefixe})-")
            ex = [e for e in ex if rx.match(e[0])]
        livrees = sum(1 for _, etat in ex if etat_court(etat) == "Livré")
        tb = tests_backend(motif_back)
        tf = specs_front(motif_front)
        pw = parcours(nums)
        cas = sum(n for _, n in tb)
        ex_txt = f"{livrees} / {len(ex)}" if ex else "non numérotées"
        lignes.append(
            f"| {nom} | {spec or '—'} | {ex_txt} | {len(tb)} classes, {cas} cas | {len(tf)} | {len(pw)} |"
        )
        if livrees and not tb and not pw:
            alertes.append(f"- **{nom}** : {livrees} exigence(s) livrée(s) sans test backend ni parcours Playwright rattaché"
                           + (f" ; seules {len(tf)} specs Vitest, qui ne tournent pas en CI." if tf else "."))
        details.append((nom, spec, ex, tb, tf, pw))

    lignes += ["", "## 2. Points d'attention", ""]
    lignes += alertes or ["- Aucun domaine avec des exigences livrées et aucun test rattaché."]
    lignes += [
        "- Les specs Vitest du frontend ne tournent pas en CI tant que le job « Frontend Tests » utilise Node 18 "
        "(voir `01_plan_qualite_tests.md`).",
        "",
        "## 3. Détail par domaine",
    ]
    for nom, spec, ex, tb, tf, pw in details:
        lignes += ["", f"### {nom}" + (f" ({spec})" if spec else ""), ""]
        if ex:
            lignes.append("| Exigence | État |")
            lignes.append("|---|---|")
            for ident, etat in ex:
                lignes.append(f"| {ident} | {etat_court(etat)} |")
            lignes.append("")
        else:
            lignes += ["Exigences non numérotées (spec à écrire ou parcours UC dans la spec).", ""]
        if tb:
            lignes.append("Tests backend : " + ", ".join(f"`{n}` ({c})" for n, c in tb) + ".")
        else:
            lignes.append("Tests backend : aucun rattaché.")
        lignes.append("")
        lignes.append(("Specs Vitest : " + ", ".join(f"`{n}`" for n in tf) + ".") if tf else "Specs Vitest : aucune rattachée.")
        lignes.append("")
        lignes.append(("Parcours Playwright : " + ", ".join(f"`{n}`" for n in pw) + ".") if pw else "Parcours Playwright : aucun.")
    return "\n".join(lignes) + "\n"


def main() -> int:
    contenu = generer()
    if "--check" in sys.argv:
        actuel = SORTIE.read_text(encoding="utf-8") if SORTIE.exists() else ""
        # La ligne du commit change à chaque génération : on la neutralise pour comparer.
        norm = lambda s: re.sub(r"au commit `[^`]*`", "", s)
        if norm(actuel) != norm(contenu):
            print("Matrice de traçabilité périmée : relancer scripts/docs/generer_matrice_tracabilite.py")
            return 1
        print("Matrice de traçabilité à jour")
        return 0
    SORTIE.write_text(contenu, encoding="utf-8")
    print(f"Écrit {SORTIE.relative_to(RACINE)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
