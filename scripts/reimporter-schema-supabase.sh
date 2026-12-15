#!/usr/bin/env bash
# Réimporte la structure Supabase dans la migration V1, puis remet à zéro la base LOCALE
# pour que Flyway la réapplique (avec les migrations suivantes et les données de démo).
#
# Usage : make db-reimport-supabase   (FORCE=1 pour passer outre le refus « V1 déjà partagée »)
#
# Pourquoi la remise à zéro : Flyway garde l'empreinte de chaque migration appliquée. Une V1
# modifiée alors que la base l'a déjà appliquée empêche le back de démarrer (checksum mismatch).
# Réservé à la phase de conception : une fois V1 partagée (develop, main, déploiement),
# toute évolution passe par une nouvelle migration (ADR 0010).
set -euo pipefail

V1="${1:?Usage : $0 <chemin de V1__schema_supabase.sql>}"
RACINE="$(cd "$(dirname "$0")/.." && pwd)"
cd "$RACINE"
COMPOSE=(docker compose)
CHEMIN_GIT="${V1#"$RACINE"/}"

# 1. Refus si V1 est déjà partagée avec l'équipe.
git fetch -q origin 2>/dev/null || echo "⚠ Impossible de joindre origin : vérification sur l'état local des branches distantes."
for branche in origin/develop origin/main; do
  if git cat-file -e "$branche:$CHEMIN_GIT" 2>/dev/null; then
    if [ "${FORCE:-}" != "1" ]; then
      echo "✘ V1 est déjà sur $branche : elle est partagée, et peut-être appliquée chez vos coéquipiers." >&2
      echo "  Pour faire évoluer la base, écrivez une nouvelle migration (V2, V3…)." >&2
      echo "  Pour forcer quand même (chaque coéquipier devra relancer cette commande) : FORCE=1" >&2
      exit 1
    fi
    echo "⚠ FORCE=1 : V1 est sur $branche ; chaque coéquipier devra lancer make db-reimport-supabase après avoir récupéré la nouvelle V1."
  fi
done

# 2. Réimport, en gardant l'ancienne version pour comparer (et la restaurer si l'import échoue).
ANCIENNE="$(mktemp)"
trap 'rm -f "$ANCIENNE"' EXIT
[ -f "$V1" ] && cp "$V1" "$ANCIENNE" || : >"$ANCIENNE"

if ! "$RACINE/scripts/importer-schema-supabase.sh" "$V1"; then
  [ -s "$ANCIENNE" ] && cp "$ANCIENNE" "$V1" && echo "↩ Ancienne V1 restaurée." >&2
  exit 1
fi

# La première ligne contient la date d'import : on l'ignore pour comparer.
if diff -q <(tail -n +2 "$ANCIENNE") <(tail -n +2 "$V1") >/dev/null; then
  echo "✔ Aucun changement de structure dans Supabase depuis le dernier import : rien à faire."
  [ -s "$ANCIENNE" ] && cp "$ANCIENNE" "$V1"   # garde la date d'import d'origine (pas de diff git inutile)
  exit 0
fi
echo
if [ ! -s "$ANCIENNE" ]; then
  echo "→ Premier import : V1 créée."
else
  echo "→ Changements de structure (- avant, + maintenant) :"
  # Seules les lignes de structure : ni lignes vides, ni réglages SET, ni commentaires de pg_dump.
  diff -u <(tail -n +2 "$ANCIENNE") <(tail -n +2 "$V1") | tail -n +3 |
    grep -E '^[-+]' | grep -vE '^[-+]\s*$|^[-+](SET |--)' || true
fi
echo

# 3. Remise à zéro de la base LOCALE (jamais de Supabase) pour que Flyway rejoue tout.
printf "Remettre à zéro la base LOCALE (données locales perdues, données de démo rechargées) ? [o/N] "
read -r reponse || reponse=""
if [ "$reponse" != "o" ]; then
  echo "V1 mise à jour, base locale inchangée. Si elle avait déjà appliqué l'ancienne V1, le back refusera"
  echo "de démarrer (checksum mismatch) tant qu'elle ne sera pas remise à zéro : make reset."
  exit 0
fi

if ! sortie="$("${COMPOSE[@]}" up -d --wait db 2>&1)"; then
  echo "$sortie" >&2
  echo "✘ La base locale n'a pas pu démarrer." >&2
  exit 1
fi
"${COMPOSE[@]}" exec -T db sh -c \
  'psql -q -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -c "drop schema public cascade; create schema public;"'
echo "✔ Base locale remise à zéro."

if [ -n "$("${COMPOSE[@]}" ps -q --status running backend)" ]; then
  "${COMPOSE[@]}" restart backend >/dev/null
  echo "↻ Back redémarré : Flyway réapplique les migrations (make logs s=backend pour suivre)."
else
  echo "Au prochain make dev, Flyway créera la structure et chargera les données de démo."
fi
