#!/usr/bin/env python3
"""Index des contrôleurs REST du backend, en Markdown, tiré du code.

Usage : python3 scripts/docs/generer_index_api.py > docs/atlas-immobilier/03_architecture/09b_index_api.md

Lit chaque classe annotée @RestController ou @Controller sous backend/src/main/java : chemin de base
(@RequestMapping de la classe), nombre de points d'accès par verbe HTTP, rôles exigés au niveau de la
classe (@PreAuthorize) et module requis (@RequiresFeature). Le contrat détaillé (paramètres,
corps, réponses) est celui d'OpenAPI, servi par le backend sur /v3/api-docs.
"""
import pathlib
import re
import sys
from collections import Counter, defaultdict

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "backend/src/main/java"
VERBS = ("Get", "Post", "Put", "Patch", "Delete")


def first_string(args: str) -> str:
    m = re.search(r'"([^"]*)"', args or "")
    return m.group(1) if m else ""


def family(path: str) -> str:
    if path.startswith("/api/public/v1"):
        return "API publique (clé d'API)"
    if path.startswith("/api/v1/portal") or path.startswith("/api/v1/public"):
        return "Portail et accès publics (sans compte)"
    if path.startswith("/api/v1/owner"):
        return "Espace propriétaire (rôle OWNER)"
    if path.startswith("/api/v1/webhooks") or "webhook" in path:
        return "Rappels de prestataires (webhooks entrants)"
    if path.startswith("/api/v1/admin") or path.startswith("/api/admin"):
        return "Administration"
    if path.startswith("/api"):
        return "Espace Pro (agences)"
    return "Autres"


rows = []
for f in sorted(SRC.rglob("*.java")):
    text = f.read_text(encoding="utf-8")
    if not re.search(r"@(Rest)?Controller\b", text):
        continue
    cls = re.search(r"\bclass\s+(\w+)", text)
    if not cls:
        continue
    head = text[: cls.start()]
    base = ""
    m = re.search(r"@RequestMapping\(([^)]*)\)", head)
    if m:
        base = first_string(m.group(1))
    roles = ""
    m = re.search(r'@PreAuthorize\("([^"]*)"\)', head)
    if m:
        roles = ", ".join(re.findall(r"'([A-Z_]+)'", m.group(1))) or m.group(1)
    feature = ""
    m = re.search(r"@RequiresFeature\(Feature\.(\w+)\)", head)
    if m:
        feature = m.group(1)
    body = text[cls.start():]
    if not base:
        paths = [first_string(a) for a in re.findall(r"@(?:Get|Post|Put|Patch|Delete|Request)Mapping\(([^)]*)\)", body)]
        paths = [p for p in paths if p]
        if paths:
            parts = [p.strip("/").split("/") for p in paths]
            common = []
            for seg in zip(*parts):
                if len(set(seg)) != 1 or seg[0].startswith("{"):
                    break
                common.append(seg[0])
            base = "/" + "/".join(common) + " (…)" if common else ""
    verbs = Counter(v for v in re.findall(r"@(\w+)Mapping\b", body) if v in VERBS)
    method_features = sorted(set(re.findall(r"@RequiresFeature\(Feature\.(\w+)\)", body)))
    if not feature and method_features:
        feature = "par méthode : " + ", ".join(method_features)
    rel = f.relative_to(SRC).as_posix()
    rows.append((family(base), base or "(chemins par méthode)", cls.group(1), verbs, roles, feature, rel))

groups = defaultdict(list)
for r in rows:
    groups[r[0]].append(r)

out = sys.stdout
out.write("# Index des contrôleurs REST (généré)\n\n")
out.write("- Type : référence générée, ne pas modifier à la main\n")
out.write("- Source de vérité : le code (`backend/src/main/java`) ; contrat détaillé : OpenAPI sur `/v3/api-docs`\n")
out.write("- Généré par : `python3 scripts/docs/generer_index_api.py`\n\n")
total = sum(sum(r[3].values()) for r in rows)
out.write(f"{len(rows)} contrôleurs, {total} points d'accès.\n")
for name in sorted(groups):
    items = sorted(groups[name], key=lambda r: r[1])
    out.write(f"\n## {name} ({len(items)})\n\n")
    out.write("| Chemin de base | Contrôleur | Points d'accès | Rôles (classe) | Module |\n|---|---|---|---|---|\n")
    for _, base, name_, verbs, roles, feature, rel in items:
        v = " ".join(f"{k.upper()} {n}" for k, n in sorted(verbs.items())) or "—"
        out.write(f"| `{base}` | [{name_}](../../../backend/src/main/java/{rel}) | {v} | {roles or '—'} | {feature or '—'} |\n")
