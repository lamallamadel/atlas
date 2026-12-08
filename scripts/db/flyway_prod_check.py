#!/usr/bin/env python3
"""Compare l'historique Flyway d'une base (lecture seule) aux migrations du dépôt.

Sur le serveur, exporter l'historique sans rien modifier :
  docker exec -i <conteneur_postgres> psql -U atlas -d atlas -At -F, \
    -c "SELECT version, success FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank" > historique.csv
Puis, depuis le dépôt :
  python3 scripts/db/flyway_prod_check.py historique.csv

Signale : migrations en échec, migrations appliquées absentes du dépôt (le démarrage échouerait en
validation), migrations du dépôt pas encore appliquées, et parmi elles celles dont le numéro est
plus bas que la dernière appliquée (refusées sans outOfOrder). Code retour 1 s'il y a un blocage.
"""
import csv
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / "backend/src/main/resources/db"
FOLDERS = ("migration", "migration-postgres")  # ce que le profil prod charge


def version_key(v: str):
    return tuple(int(p) for p in v.split("."))


def repo_versions() -> dict:
    found = {}
    for folder in FOLDERS:
        for f in sorted((ROOT / folder).glob("V*__*.sql")):
            m = re.match(r"V([\d.]+)__", f.name)
            if m:
                found[m.group(1)] = f"{folder}/{f.name}"
    return found


def main(path: str) -> int:
    applied, failed = [], []
    with open(path, newline="") as fh:
        for row in csv.reader(fh):
            if not row or not row[0].strip():
                continue
            version, ok = row[0].strip(), (row[1].strip().lower() in ("t", "true", "1") if len(row) > 1 else True)
            (applied if ok else failed).append(version)
    repo = repo_versions()
    top = max(applied, key=version_key) if applied else None
    unknown = [v for v in applied if v not in repo and version_key(v) < (900,)]
    pending = sorted((v for v in repo if v not in applied), key=version_key)
    out_of_order = [v for v in pending if top and version_key(v) < version_key(top)]

    print(f"Dernière version appliquée : {top or 'aucune'} ; {len(applied)} appliquées, {len(repo)} dans le dépôt.")
    for title, items in (
        ("En échec dans l'historique (à réparer avant tout déploiement)", failed),
        ("Appliquées mais absentes du dépôt (validation Flyway en échec au démarrage)", unknown),
        ("Plus basses que la dernière appliquée (refusées sans outOfOrder)", out_of_order),
        ("En attente (seront jouées au prochain démarrage)", [v for v in pending if v not in out_of_order]),
    ):
        print(f"\n{title} : {len(items)}")
        for v in items:
            print(f"  V{v}  {repo.get(v, '')}")
    return 1 if (failed or unknown or out_of_order) else 0


if __name__ == "__main__":
    if len(sys.argv) != 2:
        print(__doc__)
        sys.exit(2)
    sys.exit(main(sys.argv[1]))
