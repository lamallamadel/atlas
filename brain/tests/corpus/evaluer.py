"""Note une lecture des critères sur le corpus fictif (SF-27, A4).

Une case = un champ attendu ou un champ rendu. Score = cases justes / cases, par langue : un critère
inventé coûte autant qu'un critère manqué.

Avec un vrai modèle (hors CI, clés dans l'environnement du brain) :
    API_KEY=x python -m tests.corpus.evaluer
"""

import asyncio
import json
from collections import defaultdict
from pathlib import Path

CORPUS = json.loads((Path(__file__).parent / "criteres.json").read_text(encoding="utf-8"))


def _same(expected, got) -> bool:
    if isinstance(expected, list) and isinstance(got, list):
        return sorted(expected) == sorted(got)
    return expected == got


def score(lecteur) -> tuple[dict[str, float], list[str]]:
    """``lecteur(texte) -> critères``. Renvoie la note par langue et les écarts lisibles."""
    good, total, gaps = defaultdict(int), defaultdict(int), []
    for case in CORPUS:
        got, expected = lecteur(case["texte"]), case["attendu"]
        for field in sorted(set(got) | set(expected)):
            total[case["langue"]] += 1
            if _same(expected.get(field), got.get(field)):
                good[case["langue"]] += 1
            else:
                gaps.append(f"[{case['langue']}] {case['texte']} — {field} : "
                            f"attendu {expected.get(field)}, lu {got.get(field)}")
    return {k: good[k] / total[k] for k in total}, gaps


if __name__ == "__main__":
    from match import extract

    names = {"règles": lambda t: extract.rules_extract([t])[0],
             "modèle": lambda t: asyncio.run(extract.extract_criteria([{"texte": t}]))[0]}
    for name, reader in names.items():
        notes, gaps = score(reader)
        print(name, {k: round(v, 2) for k, v in notes.items()}, *gaps, sep="\n  ")
