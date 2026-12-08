#!/usr/bin/env python3
"""Routes d'écriture (POST/PUT/PATCH/DELETE) du backend qui n'apparaissent dans aucun test.

Heuristique : une route est « testée » si un même fichier de test contient le début de son chemin
(jusqu'au premier paramètre) et sa fin (après le dernier), ou si une classe de test porte le nom
de son contrôleur. Les constantes de chemin des tests (`BASE + "/x"`) sont remplacées par leur
valeur avant la recherche. C'est une estimation, utile
pour suivre une tendance et bloquer les nouvelles routes sans test.

    python scripts/tests/untested_routes.py              # liste en Markdown
    python scripts/tests/untested_routes.py --check      # échoue si une route hors base n'a pas de test
    python scripts/tests/untested_routes.py --update     # réécrit la base (après avoir ajouté des tests)
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
MAIN = ROOT / "backend/src/main/java"
TEST = ROOT / "backend/src/test/java"
BASELINE = pathlib.Path(__file__).with_name("untested-routes-baseline.txt")

MAPPING = re.compile(
    r'@(Post|Put|Patch|Delete)Mapping(?:\((?:\s*(?:value|path)\s*=\s*)?\{?\s*"([^"]*)")?'
)
BASE = re.compile(r'@RequestMapping\(\s*(?:(?:value|path)\s*=\s*)?\{?\s*"([^"]+)"')


def routes():
    for f in sorted(MAIN.rglob("*.java")):
        s = f.read_text(encoding="utf-8")
        if "@RestController" not in s and "@Controller" not in s:
            continue
        m = BASE.search(s)
        base = m.group(1) if m else ""
        for verb, path in MAPPING.findall(s):
            yield verb.upper(), (base + (path or "")).replace("//", "/"), f.stem


def fragments(path):
    """Ce qu'un test écrit de ce chemin : le début jusqu'au premier paramètre, la fin après le
    dernier (ex. "/api/v1/dossiers/" et "/calls" pour /api/v1/dossiers/{id}/calls)."""
    parts = re.split(r"\{[^}]+\}", path)
    head, tail = parts[0], parts[-1]
    if len(parts) == 1:
        return [path.rstrip("/")]
    return [f for f in (head, tail) if f.strip("/")]


CONST = re.compile(r'\bString\s+(\w+)\s*=\s*"([^"]*)"\s*;')
# Chemin construit avec une variable au milieu (`"/api/v1/dossiers/" + id + "/closing"`) : seule
# la fin littérale compte pour retrouver la fin de la route (`base + "/init"` → "/closing/init").
TAIL_CONST = re.compile(r'\bString\s+(\w+)\s*=\s*"/[^";]*"\s*\+[^;]*\+\s*"(/[^"]*)"\s*;')


def expand(text):
    """Remplace les constantes de chemin par leur valeur (`BASE + "/x"` → `"/api/…/x"`), sur
    quelques passes pour les chaînes construites en plusieurs fois (`url = BASE + "/a"`)."""
    for _ in range(3):
        consts = dict(TAIL_CONST.findall(text))
        consts.update(CONST.findall(text))
        if not consts:
            break
        changed = text
        for name, value in consts.items():
            if not value.startswith("/"):
                continue
            changed = re.sub(
                r"\b" + re.escape(name) + r'\s*\+\s*"', lambda m, v=value: '"' + v, changed
            )
            changed = re.sub(r'"\s*\+\s*"', "", changed)
        if changed == text:
            break
        text = changed
    return text


def untested():
    files = [expand(p.read_text(encoding="utf-8")) for p in TEST.rglob("*.java")]
    names = {p.stem for p in TEST.rglob("*.java")}
    out = []
    for verb, path, ctrl in routes():
        frags = fragments(path)
        if ctrl + "Test" in names or any(all(f in text for f in frags) for text in files):
            continue
        out.append(f"{verb} {path} ({ctrl})")
    return out


def main():
    missing = untested()
    total = sum(1 for _ in routes())
    if "--update" in sys.argv:
        BASELINE.write_text("".join(r + "\n" for r in missing), encoding="utf-8")
        print(f"Base mise à jour : {len(missing)} routes sans test sur {total}.")
        return 0
    if "--check" in sys.argv:
        known = (
            {l for l in BASELINE.read_text(encoding="utf-8").splitlines() if l.strip()}
            if BASELINE.exists()
            else set()
        )
        new = [r for r in missing if r not in known]
        print(f"Routes d'écriture sans test : {len(missing)} sur {total} (base : {len(known)}).")
        if new:
            print("Nouvelles routes sans test :")
            for r in new:
                print("  - " + r)
            return 1
        return 0
    print(f"## Routes d'écriture sans test : {len(missing)} sur {total}\n")
    for r in missing:
        print(f"- `{r}`")
    return 0


if __name__ == "__main__":
    sys.exit(main())
