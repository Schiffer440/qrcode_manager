#!/usr/bin/env bash
# Importe la STRUCTURE (sans les données) du schéma public de la base Supabase
# dans une migration Flyway, puis vérifie qu'elle s'applique sur un PostgreSQL vierge.
#
# Usage : make db-import-supabase   (ou : scripts/importer-schema-supabase.sh <fichier.sql>)
# Prérequis : Docker, et dans .env une ligne SUPABASE_DB_URL=postgresql://...
#   Chaîne à copier depuis le dashboard Supabase : bouton « Connect » → « Session pooler » (IPv4),
#   en remplaçant [YOUR-PASSWORD]. Caractères spéciaux du mot de passe encodés en %XX.
#
# Sécurité : l'URL (qui contient le mot de passe) n'est jamais affichée ni passée en argument
# de commande (visible dans la liste des processus) : elle va au conteneur par variable d'environnement.
# Le fichier produit ne contient que la structure : il peut être commité.
set -euo pipefail

CIBLE="${1:?Usage : $0 <fichier de migration .sql>}"
IMAGE_PG="postgres:17-alpine"   # pg_dump doit être d'une version >= à celle du serveur Supabase
CONTENEUR_VERIF="emargement-verif-migration-$$"
RACINE="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="${ENV_FILE:-$RACINE/.env}"   # surchargeable pour les tests du script

[ -f "$ENV_FILE" ] || { echo "✘ Fichier .env absent : lancez d'abord « make setup »." >&2; exit 1; }

# Lecture de la seule variable utile, sans « source » (le .env n'est pas un script) ; guillemets retirés.
# « || true » : sans la variable, grep échoue et « set -e » couperait le script avant le message d'aide.
SUPABASE_DB_URL="$({ grep -E '^SUPABASE_DB_URL=' "$ENV_FILE" || true; } | tail -n 1 | cut -d= -f2- | sed -E 's/^["'\'']//; s/["'\'']$//')"
if [ -z "$SUPABASE_DB_URL" ]; then
  echo "✘ Ajoutez dans .env : SUPABASE_DB_URL=postgresql://postgres.<ref>:<mot-de-passe>@<hôte>:5432/postgres" >&2
  echo "  (dashboard Supabase → bouton « Connect » → « Session pooler »)" >&2
  exit 1
fi
export SUPABASE_DB_URL

BRUT="$(mktemp)"
trap 'rm -f "$BRUT"; docker rm -f "$CONTENEUR_VERIF" >/dev/null 2>&1 || true' EXIT

echo "→ Export de la structure du schéma public depuis Supabase…"
# IMPORT_DOCKER_NETWORK : uniquement pour tester le script contre une base Docker locale.
if ! docker run --rm ${IMPORT_DOCKER_NETWORK:+--network "$IMPORT_DOCKER_NETWORK"} -e SUPABASE_DB_URL "$IMAGE_PG" \
  sh -c 'pg_dump "$SUPABASE_DB_URL" --schema-only --schema=public --no-owner --no-privileges' >"$BRUT"; then
  echo "✘ Échec de pg_dump. Causes fréquentes :" >&2
  echo "  - mot de passe faux, ou caractères spéciaux non encodés dans l'URL ;" >&2
  echo "  - connexion directe (db.<ref>.supabase.co, IPv6) au lieu du « Session pooler » ;" >&2
  echo "  - « server version mismatch » : le serveur Supabase est plus récent que $IMAGE_PG (changer IMAGE_PG)." >&2
  exit 1
fi

# Nettoyage de ce que Flyway ne sait pas exécuter ou qui casserait une base existante :
#  - \restrict / \unrestrict : méta-commandes psql ajoutées par pg_dump 17.6+ (pas du SQL) ;
#  - set_config('search_path', '', …) : resterait actif sur la connexion et casserait les migrations suivantes ;
#  - CREATE / COMMENT ON SCHEMA public : le schéma public existe déjà partout.
{
  echo "-- Structure du schéma public importée de Supabase le $(date '+%Y-%m-%d') (make db-import-supabase)."
  echo "-- Ne plus modifier ce fichier une fois appliqué : toute évolution passe par une nouvelle migration (V2, V3…)."
  echo "-- Voir docs/decisions/0010-migrations-flyway-import-supabase.md"
  echo
  grep -vE '^\\(un)?restrict ' "$BRUT" |
    grep -vF "SELECT pg_catalog.set_config('search_path', '', false);" |
    grep -vE '^(CREATE SCHEMA public;|COMMENT ON SCHEMA public IS )'
} >"$CIBLE"

echo "→ Vérification : application de la migration sur un PostgreSQL vierge…"
docker run -d --rm --name "$CONTENEUR_VERIF" -e POSTGRES_PASSWORD=verification "$IMAGE_PG" >/dev/null
for _ in $(seq 1 30); do
  docker exec "$CONTENEUR_VERIF" pg_isready -U postgres -q 2>/dev/null && break
  sleep 1
done
if ! docker exec -i "$CONTENEUR_VERIF" psql -q -U postgres -v ON_ERROR_STOP=1 <"$CIBLE"; then
  echo "✘ La migration ne s'applique pas sur une base vierge (erreur ci-dessus)." >&2
  echo "  Fichier gardé pour correction : $CIBLE" >&2
  echo "  Cas typique : une policy RLS qui vise un rôle propre à Supabase (authenticated, anon)." >&2
  exit 1
fi

echo "✔ Migration écrite et vérifiée : $CIBLE"
echo "  Tables créées :"
docker exec "$CONTENEUR_VERIF" psql -U postgres -At -c \
  "select '    - ' || table_name from information_schema.tables where table_schema = 'public' order by 1"
