"""Matching acheteur ↔ biens, déterministe et explicable (pas de modèle).

1. Filtres éliminatoires : type de transaction, catégorie, ville, budget (+10 % de tolérance).
2. Score pondéré sur les critères renseignés uniquement (budget, surface, ville, meublé,
   équipements, état), ramené sur 100.
3. Chaque point du score s'accompagne d'une raison lisible ; ce qui manque ou n'est pas
   vérifiable devient une alerte. Aucune raison n'est inventée.

Les caractéristiques « vues sur les photos » viennent du module vision (profil agrégé).
"""

import math
import unicodedata

from pydantic import BaseModel, Field

BUDGET_TOLERANCE = 0.10

WEIGHTS = {
    "budget": 30,
    "surface": 20,
    "ville": 15,
    "equipements": 15,
    "etat": 10,
    "meuble": 10,
    "pieces": 15,
    "localisation": 10,
    "categorie": 10,
}

# Confiance accordée à la provenance d'un équipement : vu sur les photos > déclaré par l'agence
# > simplement mentionné dans le texte.
SOURCE_SCORE = {"photos": 1.0, "declare": 0.9, "annonce": 0.8}
SOURCE_LABEL = {
    "photos": "vu sur les photos",
    "declare": "déclaré dans l'annonce",
    "annonce": "mentionné dans l'annonce",
}

# Variantes d'un même type de transaction
TRANSACTION_GROUPS = {"SALE": "SALE", "RENT": "RENT", "RENTAL": "RENT", "LEASE": "RENT", "EXCHANGE": "EXCHANGE", "SEASONAL": "RENT"}
# Mêmes catégories que PropertyCategory côté application.
CATEGORY_LABELS = {
    "APARTMENT": "appartement", "HOUSE": "maison", "VILLA": "villa", "RIAD": "riad", "STUDIO": "studio",
    "DUPLEX": "duplex", "LAND": "terrain", "OFFICE": "bureau", "COMMERCIAL": "local commercial",
    "WAREHOUSE": "entrepôt", "FARM": "ferme",
}
CONDITION_LABELS = {"neuf": "neuf", "bon_etat": "bon état", "a_rafraichir": "à rafraîchir", "a_renover": "à rénover"}

# Synonymes pour retrouver un équipement dans les photos ou le texte de l'annonce
EQUIPMENT_SYNONYMS = {
    "parking": ["parking", "garage", "place de stationnement", "box"],
    "climatisation": ["climatisation", "clim", "climatiseur"],
    "ascenseur": ["ascenseur"],
    "piscine": ["piscine"],
    "jardin": ["jardin"],
    "terrasse": ["terrasse"],
    "balcon": ["balcon"],
    "cuisine équipée": ["cuisine equipee", "cuisine amenagee"],
    "vue mer": ["vue mer", "vue sur la mer", "vue sur mer", "front de mer"],
    "chauffage": ["chauffage", "chauffage central", "radiateur"],
    "cheminée": ["cheminee"],
    "concierge": ["concierge", "gardien", "securite 24"],
}


def norm(text: str | None) -> str:
    text = unicodedata.normalize("NFKD", (text or "").lower().strip())
    return "".join(c for c in text if not unicodedata.combining(c))


# L'application enregistre des codes (APARTMENT…) ; des données plus anciennes et la démo
# portent le libellé (« Appartement »). Les deux désignent la même catégorie.
CATEGORY_ALIASES = {
    "appartement": "APARTMENT",
    "maison": "HOUSE",
    "studio": "STUDIO",
    "commercial": "COMMERCIAL",
    "local commercial": "COMMERCIAL",
    "terrain": "LAND",
    "bureau": "OFFICE",
    "entrepot": "WAREHOUSE",
    "ferme": "FARM",
}


def category_key(value: str | None) -> str:
    n = norm(value)
    return CATEGORY_ALIASES.get(n, n.upper())


def category_known(value: str | None) -> bool:
    """Faux si l'annonce n'a pas de catégorie ou en porte une qu'Atlas ne connaît pas (« Residential »)."""
    return category_key(value) in CATEGORY_LABELS


class Criteria(BaseModel):
    transaction_types: list[str] = []
    categories: list[str] = []
    cities: list[str] = []
    budget_min: float | None = Field(default=None, ge=0)
    budget_max: float | None = Field(default=None, ge=0)
    surface_min: float | None = Field(default=None, ge=0)
    surface_max: float | None = Field(default=None, ge=0)
    furnished: bool | None = None
    equipments: list[str] = []
    accepted_conditions: list[str] = []
    rooms_min: int | None = Field(default=None, ge=1)
    bedrooms_min: int | None = Field(default=None, ge=0)
    # True : le client a un animal. None : indifférent (False n'exclut rien non plus).
    pets_required: bool | None = None
    districts: list[str] = []
    center_lat: float | None = Field(default=None, ge=-90, le=90)
    center_lng: float | None = Field(default=None, ge=-180, le=180)
    max_distance_km: float | None = Field(default=None, gt=0)

    @property
    def has_center(self) -> bool:
        return None not in (self.center_lat, self.center_lng, self.max_distance_km)

    def is_empty(self) -> bool:
        return not any([
            self.transaction_types, self.categories, self.cities, self.budget_min, self.budget_max,
            self.surface_min, self.surface_max, self.furnished is not None, self.equipments,
            self.accepted_conditions, self.rooms_min, self.bedrooms_min, self.pets_required,
            self.districts, self.has_center,
        ])


class Bien(BaseModel):
    id: int
    title: str | None = None
    description: str | None = None
    category: str | None = None
    type: str | None = None
    city: str | None = None
    price: float | None = None
    surface: float | None = None
    currency: str | None = None
    # Issus de l'analyse des photos (module vision) — absents si non analysé
    vision_meuble: bool | None = None
    vision_etat: str | None = None
    vision_equipements: list[str] = []
    vision_vues: list[str] = []
    vision_pieces: list[str] = []
    # Déclaré par l'agence (colonnes de l'annonce) — absent si non renseigné
    rooms: int | None = None
    bedrooms: int | None = None
    bathrooms: int | None = None
    declared_meuble: bool | None = None
    declared_etat: str | None = None
    declared_equipements: list[str] = []
    district: str | None = None
    latitude: float | None = None
    longitude: float | None = None
    pets_allowed: bool | None = None
    fraud_statut: str | None = None
    duplicate_statut: str | None = None


class MatchResult(BaseModel):
    bien_id: int
    score_match: int
    raisons: list[str]
    alertes: list[str]
    details: dict[str, float]


def same_currency(b: Bien) -> bool:
    """Le budget du client est en dirhams ; une annonce sans monnaie l'est aussi."""
    return norm(b.currency) in ("", "mad", "dh", "dhs")


def _fmt_price(v: float, currency: str | None) -> str:
    return f"{v:,.0f}".replace(",", " ") + f" {currency or 'MAD'}"


def distance_km(lat1: float, lng1: float, lat2: float, lng2: float) -> float:
    """Distance à vol d'oiseau (haversine), en km."""
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp, dl = p2 - p1, math.radians(lng2 - lng1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 6371.0 * 2 * math.asin(min(1.0, math.sqrt(a)))


def _distance(c: Criteria, b: Bien) -> float | None:
    if not c.has_center or b.latitude is None or b.longitude is None:
        return None
    return distance_km(c.center_lat, c.center_lng, b.latitude, b.longitude)


def _fmt_km(d: float) -> str:
    return f"{d * 1000:.0f} m" if d < 1 else f"{d:.1f} km".replace(".", ",")


def exclusion_reason(c: Criteria, b: Bien) -> str | None:
    """Raison d'exclusion, ou None si le bien reste candidat."""
    if c.transaction_types:
        wanted = {TRANSACTION_GROUPS.get(t.upper(), t.upper()) for t in c.transaction_types}
        if TRANSACTION_GROUPS.get((b.type or "").upper()) not in wanted:
            return "type de transaction"
    # Une catégorie inconnue ne prouve pas que le bien ne convient pas : il reste, avec une alerte.
    if (
        c.categories
        and category_known(b.category)
        and category_key(b.category) not in {category_key(x) for x in c.categories}
    ):
        return "catégorie"
    if c.cities and norm(b.city) not in {norm(x) for x in c.cities}:
        return "ville"
    if c.budget_max and b.price and same_currency(b) and b.price > c.budget_max * (1 + BUDGET_TOLERANCE):
        return "budget"
    # Un animal refusé par l'annonce élimine ; une annonce muette sur le sujet reste candidate
    # (alerte au score).
    if c.pets_required and b.pets_allowed is False:
        return "animaux refusés"
    # Au-delà du double du rayon, le bien n'est plus « dans le secteur ».
    d = _distance(c, b)
    if d is not None and d > c.max_distance_km * 2:
        return "distance"
    return None


def _equipment_sources(b: Bien) -> tuple[str, str]:
    seen = norm(" | ".join(b.vision_equipements + b.vision_vues + b.vision_pieces))
    text = norm(f"{b.title or ''} {b.description or ''}")
    return seen, text


def _find_equipment(wanted: str, seen: str, text: str, declared: str = "") -> str | None:
    """Renvoie « photos », « declare », « annonce » ou None."""
    key = norm(wanted)
    variants = [norm(v) for v in EQUIPMENT_SYNONYMS.get(wanted, EQUIPMENT_SYNONYMS.get(key, [wanted]))]
    if key not in variants:
        variants.append(key)
    if any(v in seen for v in variants):
        return "photos"
    if any(v in declared for v in variants):
        return "declare"
    if any(v in text for v in variants):
        return "annonce"
    return None


def score_bien(c: Criteria, b: Bien) -> MatchResult:
    raisons: list[str] = []
    alertes: list[str] = []
    parts: dict[str, float] = {}

    if c.transaction_types or c.categories:
        label = CATEGORY_LABELS.get(category_key(b.category))
        if label and c.categories:
            parts["categorie"] = 1.0
            raisons.append(f"Type de bien recherché ({label})")
        elif c.categories:
            parts["categorie"] = 0.5
            alertes.append(
                f"Catégorie « {b.category.strip()} » inconnue d'Atlas : type de bien à vérifier"
                if (b.category or "").strip()
                else "Catégorie non renseignée : type de bien à vérifier"
            )

    # Budget
    if c.budget_min or c.budget_max:
        if b.price is None:
            parts["budget"] = 0.5
            alertes.append("Prix non renseigné")
        elif not same_currency(b):
            # Aucun taux de change dans Atlas : deux monnaies ne se comparent pas.
            parts["budget"] = 0.5
            alertes.append(f"Prix en {b.currency.strip().upper()} ({_fmt_price(b.price, b.currency)}) : à convertir, budget non comparé")
        else:
            lo, hi = c.budget_min or 0, c.budget_max
            if hi and b.price > hi:
                over = (b.price - hi) / hi
                parts["budget"] = max(0.0, 1 - over / BUDGET_TOLERANCE)
                alertes.append(f"Dépasse le budget de {over * 100:.0f} % ({_fmt_price(b.price, b.currency)})")
            elif b.price < lo:
                parts["budget"] = 0.8
                raisons.append(f"Sous le budget ({_fmt_price(b.price, b.currency)})")
            else:
                parts["budget"] = 1.0
                raisons.append(f"Dans le budget ({_fmt_price(b.price, b.currency)})")

    # Surface
    if c.surface_min or c.surface_max:
        if b.surface is None:
            parts["surface"] = 0.5
            alertes.append("Surface non renseignée")
        elif c.surface_min and b.surface < c.surface_min:
            ratio = b.surface / c.surface_min
            parts["surface"] = ratio**2
            alertes.append(f"Surface inférieure au minimum ({b.surface:g} m² pour {c.surface_min:g} m²)")
        elif c.surface_max and b.surface > c.surface_max:
            parts["surface"] = 0.8
            raisons.append(f"Surface plus grande que demandé ({b.surface:g} m²)")
        else:
            parts["surface"] = 1.0
            raisons.append(f"Surface adaptée ({b.surface:g} m²)")

    # Ville (déjà filtrée : si renseignée, elle correspond)
    if c.cities:
        parts["ville"] = 1.0
        raisons.append(f"Ville recherchée ({b.city})")

    # Équipements souhaités
    if c.equipments:
        seen, text = _equipment_sources(b)
        declared = norm(" | ".join(b.declared_equipements))
        found = 0.0
        for wanted in c.equipments:
            where = _find_equipment(wanted, seen, text, declared)
            if where:
                found += SOURCE_SCORE[where]
                raisons.append(f"{wanted.capitalize()} ({SOURCE_LABEL[where]})")
            else:
                alertes.append(f"{wanted.capitalize()} : non trouvé")
        parts["equipements"] = found / len(c.equipments)

    # État
    if c.accepted_conditions:
        etat = b.vision_etat or b.declared_etat
        label = CONDITION_LABELS.get(etat, etat) if etat else None
        if not etat:
            parts["etat"] = 0.5
            alertes.append("État non vérifié (photos non analysées)")
        elif etat in c.accepted_conditions:
            parts["etat"] = 1.0 if b.vision_etat else 0.9
            raisons.append(f"État : {label}" + ("" if b.vision_etat else " (déclaré dans l'annonce)"))
        else:
            parts["etat"] = 0.0
            alertes.append(f"État {'apparent ' if b.vision_etat else 'déclaré '}« {label} » non souhaité")
        if b.vision_etat and b.declared_etat and b.vision_etat != b.declared_etat:
            alertes.append(
                f"Les photos montrent un état « {CONDITION_LABELS.get(b.vision_etat, b.vision_etat)} » "
                f"alors que l'annonce déclare « {CONDITION_LABELS.get(b.declared_etat, b.declared_etat)} »"
            )

    # Meublé
    if c.furnished is not None:
        meuble = b.vision_meuble if b.vision_meuble is not None else b.declared_meuble
        if meuble is None:
            parts["meuble"] = 0.5
            alertes.append("Meublé : non vérifié")
        elif meuble == c.furnished:
            parts["meuble"] = 1.0 if b.vision_meuble is not None else 0.9
            raisons.append(("Meublé" if c.furnished else "Non meublé") + ("" if b.vision_meuble is not None else " (déclaré dans l'annonce)"))
        else:
            parts["meuble"] = 0.0
            alertes.append("Meublé alors que non souhaité" if meuble else "Non meublé")
        if b.vision_meuble is not None and b.declared_meuble is not None and b.vision_meuble != b.declared_meuble:
            alertes.append("Les photos et l'annonce ne s'accordent pas sur le meublé")

    # Pièces et chambres : moyenne des critères renseignés
    if c.rooms_min or c.bedrooms_min:
        subs: list[float] = []
        for wanted, have, name in ((c.rooms_min, b.rooms, "pièces"), (c.bedrooms_min, b.bedrooms, "chambres")):
            if not wanted:
                continue
            if have is None:
                subs.append(0.5)
                alertes.append(f"Nombre de {name} non renseigné")
            elif have >= wanted:
                subs.append(1.0)
                raisons.append(f"{have} {name} (minimum {wanted})")
            else:
                subs.append((have / wanted) ** 2)
                alertes.append(f"Seulement {have} {name} pour {wanted} souhaitées")
        parts["pieces"] = sum(subs) / len(subs)

    # Localisation : quartier et/ou distance au secteur
    loc: list[float] = []
    if c.districts:
        wanted_d = {norm(x) for x in c.districts}
        if not b.district:
            loc.append(0.5)
            alertes.append("Quartier non renseigné")
        elif norm(b.district) in wanted_d:
            loc.append(1.0)
            raisons.append(f"Quartier recherché ({b.district})")
        else:
            loc.append(0.3)
            alertes.append(f"Quartier « {b.district} » hors de ceux recherchés")
    if c.has_center:
        d = _distance(c, b)
        if d is None:
            loc.append(0.5)
            alertes.append("Position non renseignée : distance au secteur inconnue")
        elif d <= c.max_distance_km:
            loc.append(1.0 - 0.3 * d / c.max_distance_km)
            raisons.append(f"À {_fmt_km(d)} du secteur recherché")
        else:
            loc.append(max(0.0, 0.7 * (2 - d / c.max_distance_km)))
            alertes.append(f"À {_fmt_km(d)} du secteur, au-delà des {c.max_distance_km:g} km souhaités")
    if loc:
        parts["localisation"] = sum(loc) / len(loc)

    # Animaux : seule une annonce qui ne dit rien mérite une alerte (celles qui refusent sont exclues)
    if c.pets_required:
        if b.pets_allowed is None:
            alertes.append("Animaux : non précisé par l'annonce")
        else:
            raisons.append("Animaux acceptés")

    total_weight = sum(WEIGHTS[k] for k in parts)
    score = round(100 * sum(WEIGHTS[k] * v for k, v in parts.items()) / total_weight) if total_weight else 0

    # Signaux de confiance : on avertit et on pénalise, sans exclure
    if b.fraud_statut == "FRAUDULEUX":
        score -= 30
        alertes.insert(0, "Annonce signalée comme fraude probable")
    elif b.fraud_statut == "SUSPECT":
        score -= 10
        alertes.insert(0, "Annonce signalée comme suspecte")
    if b.duplicate_statut:
        alertes.append("Doublon possible d'une autre annonce")

    return MatchResult(
        bien_id=b.id,
        score_match=max(0, min(100, score)),
        raisons=raisons,
        alertes=alertes,
        details={k: round(v, 2) for k, v in parts.items()},
    )


def match(c: Criteria, biens: list[Bien], limit: int = 50) -> tuple[list[MatchResult], dict[str, int]]:
    """Renvoie (résultats triés, nombre de biens exclus par raison)."""
    results: list[MatchResult] = []
    excluded: dict[str, int] = {}
    for b in biens:
        reason = exclusion_reason(c, b)
        if reason:
            excluded[reason] = excluded.get(reason, 0) + 1
            continue
        results.append(score_bien(c, b))
    results.sort(key=lambda r: (-r.score_match, r.bien_id))
    return results[:limit], excluded
