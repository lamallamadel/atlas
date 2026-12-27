#!/usr/bin/env python3
"""Dictionnaire des tables PostgreSQL, en Markdown, tiré des migrations Flyway.

Usage : python3 scripts/docs/generer_dictionnaire_donnees.py > docs/atlas-immobilier/03_architecture/10b_dictionnaire_tables.md

Rejoue dans l'ordre des versions les CREATE TABLE, ALTER TABLE (ADD/DROP/RENAME COLUMN, RENAME TO) et
DROP TABLE de backend/src/main/resources/db/migration et db/migration-postgres. Lecture approchée
(pas un analyseur SQL) : le schéma réel reste la référence, `\\d+ <table>` dans psql.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
DIRS = [ROOT / "backend/src/main/resources/db/migration", ROOT / "backend/src/main/resources/db/migration-postgres"]
CONSTRAINT = {"constraint", "primary", "foreign", "unique", "check", "exclude", "index", "key"}


def version(p: pathlib.Path) -> tuple:
    m = re.match(r"V(\d+)(?:[._](\d+))?__", p.name)
    return (int(m.group(1)), int(m.group(2) or 0)) if m else (10**9, 0)


def split_top(body: str):
    depth, cur, out = 0, "", []
    for ch in body:
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
        if ch == "," and depth == 0:
            out.append(cur)
            cur = ""
        else:
            cur += ch
    out.append(cur)
    return [x.strip() for x in out if x.strip()]


def clean(sql: str) -> str:
    sql = re.sub(r"--[^\n]*", "", sql)
    return re.sub(r"/\*.*?\*/", "", sql, flags=re.S)


def name(token: str) -> str:
    return token.strip('"`').split(".")[-1].lower()


tables = {}
files = sorted((f for d in DIRS if d.exists() for f in d.glob("V*.sql")), key=version)
for f in files:
    v = f.name.split("__")[0]
    folder = "" if f.parent.name == "migration" else " (PostgreSQL)"
    sql = clean(f.read_text(encoding="utf-8", errors="replace"))
    for stmt in sql.split(";"):
        s = stmt.strip()
        m = re.match(r"create\s+table\s+(?:if\s+not\s+exists\s+)?([\w.\"]+)\s*\((.*)\)", s, re.I | re.S)
        if m:
            t = name(m.group(1))
            cols = []
            for part in split_top(m.group(2)):
                first = part.split()[0].strip('"').lower()
                if first not in CONSTRAINT:
                    cols.append(first)
            tables[t] = {"created": v + folder, "cols": cols, "changed": [], "dropped": None}
            continue
        m = re.match(r"drop\s+table\s+(?:if\s+exists\s+)?([\w.\", ]+?)(?:\s+(?:cascade|restrict))?\s*$", s, re.I)
        if m:
            for t in [name(x) for x in m.group(1).split(",")]:
                if t in tables:
                    tables[t]["dropped"] = v
            continue
        m = re.match(r"alter\s+table\s+(?:if\s+exists\s+)?(?:only\s+)?([\w.\"]+)\s+(.*)", s, re.I | re.S)
        if not m or name(m.group(1)) not in tables:
            continue
        t, rest = name(m.group(1)), m.group(2)
        info = tables[t]
        r = re.match(r"rename\s+to\s+([\w\"]+)", rest, re.I)
        if r:
            new = name(r.group(1))
            tables[new] = info
            del tables[t]
            info["changed"].append(v)
            continue
        touched = False
        for c in re.findall(r"add\s+(?:column\s+)?(?:if\s+not\s+exists\s+)?([\w\"]+)", rest, re.I):
            c = c.strip('"').lower()
            if c not in CONSTRAINT and c not in info["cols"]:
                info["cols"].append(c)
                touched = True
        for c in re.findall(r"drop\s+column\s+(?:if\s+exists\s+)?([\w\"]+)", rest, re.I):
            c = c.strip('"').lower()
            if c in info["cols"]:
                info["cols"].remove(c)
                touched = True
        for a, b in re.findall(r"rename\s+column\s+([\w\"]+)\s+to\s+([\w\"]+)", rest, re.I):
            a, b = a.strip('"').lower(), b.strip('"').lower()
            if a in info["cols"]:
                info["cols"][info["cols"].index(a)] = b
                touched = True
        if touched and v not in info["changed"]:
            info["changed"].append(v)

live = {t: i for t, i in tables.items() if not i["dropped"]}
out = sys.stdout
out.write("# Dictionnaire des tables (généré)\n\n")
out.write("- Type : référence générée, ne pas modifier à la main\n")
out.write("- Source de vérité : les migrations Flyway ; schéma réel : `\\d+ <table>` dans psql\n")
out.write("- Généré par : `python3 scripts/docs/generer_dictionnaire_donnees.py`\n\n")
out.write(f"{len(files)} migrations lues, {len(live)} tables présentes")
dropped = sorted(t for t, i in tables.items() if i["dropped"])
out.write(f", {len(dropped)} supprimées depuis.\n\n" if dropped else ".\n\n")
out.write("Lecture approchée : une colonne ajoutée par une instruction inhabituelle peut manquer. "
          "La colonne `org_id` signale une table cloisonnée par agence.\n\n")
out.write("| Table | Créée | Modifiée | Agence (`org_id`) | Colonnes |\n|---|---|---|---|---|\n")
for t in sorted(live):
    i = live[t]
    changed = ", ".join(i["changed"][-4:]) + (" …" if len(i["changed"]) > 4 else "")
    org = "oui" if "org_id" in i["cols"] else ""
    out.write(f"| `{t}` | {i['created']} | {changed or '—'} | {org} | {', '.join(i['cols'])} |\n")
if dropped:
    out.write("\n## Tables supprimées\n\n| Table | Créée | Supprimée |\n|---|---|---|\n")
    for t in dropped:
        out.write(f"| `{t}` | {tables[t]['created']} | {tables[t]['dropped']} |\n")
