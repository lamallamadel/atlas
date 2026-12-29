#!/usr/bin/env bash
# Sauvegarde puis restauration des photos et documents, sur un faux backend et une fausse base
# jetables. Ne touche aucun conteneur ni volume existant.
set -euo pipefail
cd "$(dirname "$0")/../.."
export MSYS_NO_PATHCONV=1

app="atlas-test-fichiers-app-$$"; pg="atlas-test-fichiers-pg-$$"; image="postgres:16-alpine"
dir="$(mktemp -d)"
cleanup() { docker rm -f -v "$app" "$pg" > /dev/null 2>&1 || true; rm -rf "$dir"; }
trap cleanup EXIT
fail() { echo "ECHEC : $1" >&2; exit 1; }
backup() { APP_CONTAINER="$app" PG_CONTAINER="$pg" BACKUP_DIR="$dir" infra/scripts/backup-files.sh essai 2>&1; }

docker run -d --name "$app" --network none -v /app/storage --entrypoint sleep "$image" 600 > /dev/null
docker run -d --name "$pg" --network none -e POSTGRES_PASSWORD=essai -e POSTGRES_USER=essai -e POSTGRES_DB=essai "$image" > /dev/null
docker exec "$app" sh -c 'mkdir -p /app/storage/ORG-1/a && printf photo > "/app/storage/ORG-1/a/x_Plan été.jpg" && head -c 300000 /dev/urandom > /app/storage/ORG-1/doc.pdf'
before="$(docker exec "$app" sh -c 'cd /app/storage && find . -type f -exec sha256sum {} + | sort')"
sql() { docker exec "$pg" psql -h 127.0.0.1 -U essai -d essai -v ON_ERROR_STOP=1 -qc "$1"; }
for _ in $(seq 1 30); do sql 'SELECT 1' > /dev/null 2>&1 && break; sleep 1; done
sql "CREATE TABLE annonce_media(storage_path text); CREATE TABLE document(storage_path text);
     CREATE TABLE organization(logo_path text); CREATE TABLE user_profile(photo_path text);
     CREATE TABLE document_version(storage_path text); CREATE TABLE contract_template(storage_path text);
     CREATE TABLE signature_request(certificate_path text);
     INSERT INTO annonce_media VALUES ('ORG-1/a/x_Plan été.jpg'), (NULL); INSERT INTO document VALUES ('ORG-1/doc.pdf')"

out="$(backup)" || fail "sauvegarde : $out"
grep -q '2 fichier(s)' <<< "$out" || fail "compte attendu 2 : $out"
grep -q 'absent(s) du stockage' <<< "$out" && fail "fausse alerte : $out"
file="$(ls "$dir"/atlas-fichiers-*-essai.tar.gz)"
BACKUP_DIR="$dir" infra/scripts/restore-files.sh | grep -q 'réussie : 2 fichier' || fail "essai de restauration"

docker exec "$app" sh -c 'rm -rf /app/storage/ORG-1'
sleep 1; out="$(backup)"
grep -q '2 fichier(s) cité(s) par la base absent(s)' <<< "$out" || fail "perte non signalée : $out"

infra/scripts/restore-files.sh --vers "$app" "$file" > /dev/null
after="$(docker exec "$app" sh -c 'cd /app/storage && find . -type f -exec sha256sum {} + | sort')"
[ "$before" = "$after" ] || fail "contenu différent après la remise en place"

# Une lecture qui échoue dans le conteneur ne doit pas passer pour une sauvegarde.
mkdir "$dir/bin"
cat > "$dir/bin/docker" <<'F'
#!/usr/bin/env bash
args=("$@")
for i in "${!args[@]}"; do args[i]="${args[i]/tar -cf - ./tar -cf - . absent}"; done
exec "$VRAI_DOCKER" "${args[@]}"
F
chmod +x "$dir/bin/docker"
avant="$(ls "$dir" | grep -c 'tar.gz')"
if out="$(VRAI_DOCKER="$(command -v docker)" PATH="$dir/bin:$PATH" backup)"; then fail "lecture incomplète acceptée"; fi
grep -q 'lecture du stockage incomplète' <<< "$out" || fail "mauvaise raison : $out"
[ "$(ls "$dir" | grep -c 'tar.gz')" = "$avant" ] || fail "archive incomplète gardée"

head -c 100000 "$file" > "$dir/atlas-fichiers-tronquee.tar.gz"
infra/scripts/restore-files.sh "$dir/atlas-fichiers-tronquee.tar.gz" > /dev/null 2>&1 && fail "archive tronquée acceptée"
APP_CONTAINER="$pg" PG_CONTAINER="$pg" BACKUP_DIR="$dir" infra/scripts/backup-files.sh > /dev/null 2>&1 && fail "conteneur sans volume accepté"
[ -z "$(ls "$dir" | grep partial || true)" ] || fail "fichier partiel laissé"
echo "Sauvegarde et restauration des fichiers : OK"
