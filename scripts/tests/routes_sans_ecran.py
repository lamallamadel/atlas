#!/usr/bin/env python3
"""Routes du backend sans écran : pour chaque contrôleur, le frontend l'appelle-t-il depuis un
écran atteignable ?

Trois états :
  - « aucun appel »  : aucun fichier du frontend ne contient les segments de ses chemins ;
  - « non branché »  : seul du code jamais importé depuis main.ts l'appelle (service ou page
                       orphelins, hors routes) ;
  - « écran »        : un fichier atteignable depuis main.ts (routes et imports, y compris
                       chargement paresseux) l'appelle.
Et dans l'autre sens, les appels du frontend atteignable vers un chemin que le backend n'a pas.

Heuristique (chemins reconnus par leurs segments littéraux) : à relire à la main avant de conclure.

    python scripts/tests/routes_sans_ecran.py            # tableau Markdown
"""
import json
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parents[2]
JAVA = ROOT / "backend/src/main/java"
APP = ROOT / "frontend/src/app"
MAP = re.compile(r'@(Get|Post|Put|Patch|Delete)Mapping(?:\((?:\s*(?:value|path)\s*=\s*)?\{?\s*"([^"]*)")?')
BASE = re.compile(r'@RequestMapping\(\s*(?:(?:value|path)\s*=\s*)?\{?\s*"([^"]+)"')
IMP = re.compile(
    r"""(?:import|export)\s[^;]*?from\s+['"](\.[^'"]+)['"]|import\(\s*['"](\.[^'"]+)['"]\s*\)""", re.S
)
SKIP = {"api", "v1", "v2"}


def controllers():
    out = {}
    for f in sorted(JAVA.rglob("*.java")):
        s = f.read_text(encoding="utf-8")
        if "@RestController" not in s and "@Controller" not in s:
            continue
        m = BASE.search(s)
        base, body = (m.group(1), s[m.end():]) if m else ("", s)
        rs = [(v.upper(), (base + (p or "")).replace("//", "/")) for v, p in MAP.findall(body)]
        if rs:
            out[f.stem] = rs
    return out


def reachable():
    def resolve(base, rel):
        p = (base.parent / rel).resolve()
        for c in (pathlib.Path(str(p) + ".ts"), p / "index.ts"):
            if c.exists():
                return c
        return None

    seen, stack = set(), [(ROOT / "frontend/src/main.ts").resolve()]
    while stack:
        f = stack.pop()
        if f in seen:
            continue
        seen.add(f)
        for m in IMP.finditer(f.read_text(encoding="utf-8")):
            r = resolve(f, next(g for g in m.groups() if g))
            if r and r not in seen:
                stack.append(r)
    return seen


def segments(path):
    return [x for x in path.split("/") if x and not x.startswith("{") and x not in SKIP]


def main():
    sources = {
        f.resolve(): f.read_text(encoding="utf-8")
        for f in APP.rglob("*.ts")
        if not f.name.endswith((".spec.ts", ".stories.ts"))
    }
    reach = reachable()
    rows = []
    for ctrl, rs in controllers().items():
        callers = set()
        for _, path in rs:
            sg = segments(path)
            if not sg:
                continue
            for f, text in sources.items():
                if all(re.search("/" + re.escape(s) + r"(?![A-Za-z0-9-])", text) for s in sg):
                    callers.add(f)
        if not callers:
            state = "aucun appel"
        elif not callers & reach:
            state = "non branché"
        else:
            state = "écran"
        rows.append((state, ctrl, rs, sorted(str(c.relative_to(APP)) for c in callers)))

    order = {"aucun appel": 0, "non branché": 1, "écran": 2}
    print("| État | Contrôleur | Routes | Exemple | Appelé par |\n|---|---|---|---|---|")
    for state, ctrl, rs, callers in sorted(rows, key=lambda r: (order[r[0]], r[1])):
        if state == "écran":
            continue
        print(f"| {state} | {ctrl} | {len(rs)} | `{rs[0][0]} {rs[0][1]}` | {', '.join(callers) or '—'} |")
    n = {s: sum(1 for r in rows if r[0] == s) for s in order}
    print(f"\n{len(rows)} contrôleurs : {n['écran']} avec écran, {n['non branché']} non branchés, "
          f"{n['aucun appel']} sans aucun appel.")

    # Sens inverse : appels du frontend atteignable vers un chemin inconnu du backend.
    pats = [
        re.compile("^" + re.sub(r"\\\{[^}]+\\\}", "[^/]+", re.escape(p.rstrip("/"))) + "$")
        for rs in controllers().values() for _, p in rs
    ]
    missing = set()
    for f, text in sources.items():
        if f not in reach:
            continue
        consts = dict(re.findall(r"(\w+)\s*=\s*['`](/api[^'`$]*)['`]", text))
        urls = [m.group(1) for m in re.finditer(r"[`'](/api/[^`']*)[`']", text)]
        urls += [consts[m.group(1)] + m.group(2) for m in re.finditer(r"`\$\{this\.(\w+)\}(/[^`]*)`", text)
                 if m.group(1) in consts]
        for u in urls:
            norm = re.sub(r"\$\{[^}]+\}", "X", u).split("?")[0].rstrip("/")
            if "..." in norm or "**" in norm:
                continue
            if norm.count("/") > 3 and not any(p.match(norm) for p in pats):
                missing.add((str(f.relative_to(APP)), norm))
    if missing:
        print("\nAppels d'écrans vers une route absente du backend :\n")
        for f, u in sorted(missing):
            print(f"- `{u}` ({f})")


if __name__ == "__main__":
    main()
