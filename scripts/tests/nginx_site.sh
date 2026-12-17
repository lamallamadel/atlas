#!/usr/bin/env bash
# Sert le build de production avec infra/nginx.conf et vérifie les adresses que le navigateur
# demande : le build localisé range chaque langue dans dist/frontend/browser/<langue>.
# Usage : scripts/tests/nginx_site.sh (nginx installé, `npm run build` déjà fait).
set -euo pipefail
cd "$(dirname "$0")/../.."
dist="$PWD/frontend/dist/frontend"
port="${PORT:-8099}"
tmp="$(mktemp -d)"
chmod 755 "$tmp"
[ -f "$dist/browser/fr/index.html" ] || { echo "Build absent : lancer npm run build dans frontend/"; exit 2; }
ln -s "$dist" "$tmp/html"

sed -e "s#/usr/share/nginx/html#$tmp/html#g" \
    -e "s#listen 80 default_server#listen $port default_server#" -e '/listen \[::\]/d' \
    -e 's#server backend:8080#server 127.0.0.1:9#' -e 's#server brain:8000#server 127.0.0.1:9#' \
    infra/nginx.conf > "$tmp/site.conf"
cat > "$tmp/nginx.conf" <<EOF
user $(id -un) $(id -gn);
pid $tmp/pid; error_log $tmp/error.log;
events {}
http { include /etc/nginx/mime.types; access_log off; include $tmp/site.conf; }
EOF
nginx -c "$tmp/nginx.conf"
trap 'kill "$(cat "$tmp/pid")"; rm -rf "$tmp"' EXIT
sleep 0.5

fail=0
check() { # adresse, type attendu, texte attendu
  local out code
  out="$(curl -s --noproxy '*' -w '\n%{http_code} %{content_type}' "http://127.0.0.1:$port$1")"
  code="${out##*$'\n'}"
  if [[ "$code" == "200 $2"* && "$out" == *"$3"* ]]; then echo "ok   $1"; else echo "KO   $1 -> $code"; fail=1; fi
}
main="$(basename "$(ls "$dist"/browser/fr/main-*.js)")"
check /                       text/html '<html lang="fr"'
check /recherche              text/html '<html lang="fr"'
check /pro/mandats            text/html '<html lang="fr"'
check /fr/pro/mandats         text/html '<html lang="fr"'
check /en/                    text/html '<html lang="en"'
check /es/recherche           text/html '<html lang="es"'
check "/fr/$main"             application/javascript ''
check /service-worker.js      application/javascript 'CACHE_VERSION'
check /robots.txt             text/plain 'User-agent'
check /favicon.ico            image/ ''
exit $fail
