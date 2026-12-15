#!/bin/sh
# Démarrage du serveur Angular dans docker-compose.local.yml.
#
# node_modules vit dans un volume Docker (pas sur le disque Windows) et n'est
# réinstallé que si package-lock.json a changé depuis la dernière installation.
# Le cache npm et le cache Angular (.angular) sont aussi dans des volumes, donc
# un redémarrage ne recompile que ce qui a changé.
set -eu

cd /app
STAMP=node_modules/.atlas-lock.sha256
WANT=$(sha256sum package-lock.json package.json | sha256sum | cut -d' ' -f1)

if [ ! -f "$STAMP" ] || [ "$(cat "$STAMP")" != "$WANT" ]; then
    echo "[frontend] package-lock.json a changé (ou premier démarrage) : installation des dépendances..."
    # Vide le volume sans supprimer le point de montage (npm ci échouerait en EBUSY).
    find node_modules -mindepth 1 -maxdepth 1 -exec rm -rf {} +
    # HUSKY=0 : pas de dépôt git dans le conteneur, le script prepare ne doit rien faire.
    # Retries : une coupure réseau pendant le téléchargement ne doit pas tout faire échouer
    # (les paquets déjà reçus restent dans le volume de cache npm).
    HUSKY=0 npm ci --no-audit --no-fund --loglevel=error --prefer-offline \
        --fetch-retries=5 --fetch-retry-mintimeout=10000 --fetch-retry-maxtimeout=120000
    echo "$WANT" > "$STAMP"
else
    echo "[frontend] Dépendances à jour, installation ignorée."
fi

# NG_POLL (ms) : à définir si les modifications de fichiers faites sous Windows
# ne déclenchent pas de rechargement (événements non transmis au conteneur).
POLL_ARGS=""
if [ -n "${NG_POLL:-}" ]; then
    POLL_ARGS="--poll ${NG_POLL}"
fi

# shellcheck disable=SC2086
exec npx ng serve --proxy-config proxy.conf.json --host 0.0.0.0 $POLL_ARGS
