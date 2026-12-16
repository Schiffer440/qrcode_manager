# Commandes rapides du projet d'émargement.
# `make` (ou `make help`) affiche la liste des commandes disponibles.

.DEFAULT_GOAL := help
.PHONY: help setup check up dev down restart stop ps logs build rebuild reset \
        mock db db-shell mail sh-back sh-front \
        front-install front-start front-mock front-test front-e2e front-build \
        back-run back-test back-build test

COMPOSE := docker compose
FRONT   := frontend
BACK    := backend
MIGRATION_V1 := $(BACK)/src/main/resources/db/migration/V1__schema_supabase.sql
s       ?=

# ---------------------------------------------------------------------------
##@ Aide
# ---------------------------------------------------------------------------

help: ## Affiche cette aide
	@awk 'BEGIN {FS = ":.*##"; printf "\nUsage : make \033[36m<commande>\033[0m [s=<service>]\n"} \
		/^[a-zA-Z_-]+:.*?##/ { printf "  \033[36m%-15s\033[0m %s\n", $$1, $$2 } \
		/^##@/ { printf "\n\033[1m%s\033[0m\n", substr($$0, 5) }' $(MAKEFILE_LIST)
	@printf "\nServices : db, mailpit, backend, frontend (ex. make logs s=backend)\n\n"

# ---------------------------------------------------------------------------
##@ Premier lancement (sur un nouveau PC)
# ---------------------------------------------------------------------------

check: ## Vérifie que les outils nécessaires sont installés
	@command -v docker >/dev/null || { echo "✗ Docker n'est pas installé"; exit 1; }
	@docker compose version >/dev/null 2>&1 || { echo "✗ Docker Compose (v2) est introuvable"; exit 1; }
	@docker info >/dev/null 2>&1 || { echo "✗ Le démon Docker ne répond pas (est-il démarré ?)"; exit 1; }
	@echo "✓ Docker et Docker Compose sont prêts"
	@command -v node >/dev/null && echo "✓ Node $$(node -v) (facultatif, pour travailler hors Docker)" || echo "• Node absent : facultatif si tout passe par Docker"
	@command -v java >/dev/null && echo "✓ Java présent (facultatif, pour travailler hors Docker)" || echo "• Java absent : facultatif si tout passe par Docker"

setup: check ## Prépare le projet : crée le .env (avec un secret JWT propre à ce poste) puis construit les images
	@test -f .env || { cp .env.example .env && echo "✓ .env créé à partir de .env.example"; }
	@# Secret de signature des jetons (ADR 0011) : généré ici, jamais copié d'un fichier commité.
	@# Relançable sans risque : un secret déjà présent dans .env est conservé.
	@if ! grep -Eq '^JWT_SECRET=.{32,}' .env; then \
	  secret=$$(head -c 48 /dev/urandom | base64 | tr -d '\n'); \
	  grep -v '^JWT_SECRET=' .env > .env.tmp && echo "JWT_SECRET=$$secret" >> .env.tmp && mv .env.tmp .env; \
	  echo "✓ JWT_SECRET généré dans .env"; \
	fi
	$(COMPOSE) build
	@printf "\n✓ Prêt. Lancez « make dev » (ou « make up »).\n"

# ---------------------------------------------------------------------------
##@ Docker : toute la stack
# ---------------------------------------------------------------------------

up: ## Démarre tout en arrière-plan (front, back, base, mailpit)
	$(COMPOSE) up --build -d
	@$(MAKE) --no-print-directory urls

dev: ## Démarre tout avec rechargement auto des sources (Ctrl+C pour arrêter)
	@$(MAKE) --no-print-directory urls
	$(COMPOSE) up --build --watch

down: ## Arrête et supprime les conteneurs (les données de la base sont gardées)
	$(COMPOSE) down

stop: ## Met les conteneurs en pause sans les supprimer
	$(COMPOSE) stop

restart: ## Redémarre un service (s=backend) ou toute la stack
	$(COMPOSE) restart $(s)

ps: ## Liste les conteneurs et leur état de santé
	$(COMPOSE) ps

logs: ## Suit les logs d'un service (s=backend) ou de tous
	$(COMPOSE) logs -f --tail=100 $(s)

build: ## Construit les images (s=backend pour une seule)
	$(COMPOSE) build $(s)

rebuild: ## Reconstruit sans cache puis redémarre
	$(COMPOSE) build --no-cache $(s)
	$(COMPOSE) up -d $(s)

reset: ## ⚠ Arrête tout ET efface la base de données locale
	@printf "Effacer définitivement les données de la base locale ? [o/N] " && read rep && [ "$$rep" = "o" ]
	$(COMPOSE) down -v

urls:
	@printf "\n  Front   → http://localhost:4200\n  API     → http://localhost:8080/api\n  Mailpit → http://localhost:8025\n\n"

# ---------------------------------------------------------------------------
##@ Docker : services ciblés
# ---------------------------------------------------------------------------

mock: ## Lance uniquement le front, branché sur les mocks MSW (sans back)
	NG_CONFIGURATION=mock $(COMPOSE) up --build --no-deps --watch frontend

db: ## Lance uniquement la base PostgreSQL (pour un back lancé hors Docker)
	$(COMPOSE) up -d db

db-import-supabase: ## Importe la structure de la base Supabase (SUPABASE_DB_URL dans .env) en migration V1
	@if [ -f $(MIGRATION_V1) ] && [ "$(FORCE)" != "1" ]; then \
	  echo "✘ $(MIGRATION_V1) existe déjà. Une migration appliquée ne se modifie plus :"; \
	  echo "  écrivez une nouvelle migration (V2...), ou relancez avec FORCE=1 si V1 n'a encore été appliquée nulle part."; \
	  exit 1; \
	fi
	./scripts/importer-schema-supabase.sh $(MIGRATION_V1)

db-reimport-supabase: ## Réimporte la structure Supabase dans V1 et remet à zéro la base locale (conception uniquement)
	FORCE=$(FORCE) ./scripts/reimporter-schema-supabase.sh $(MIGRATION_V1)

db-shell: ## Ouvre psql dans la base locale
	$(COMPOSE) exec db sh -c 'psql -U "$$POSTGRES_USER" -d "$$POSTGRES_DB"'

mail: ## Lance Mailpit (emails interceptés) → http://localhost:8025
	$(COMPOSE) up -d mailpit

sh-back: ## Ouvre un shell dans le conteneur du back
	$(COMPOSE) exec backend sh

sh-front: ## Ouvre un shell dans le conteneur du front
	$(COMPOSE) exec frontend sh

# ---------------------------------------------------------------------------
##@ Front (Angular, hors Docker — nécessite Node 22.22+)
# ---------------------------------------------------------------------------

front-install: ## Installe les dépendances du front
	cd $(FRONT) && npm ci

front-start: ## Serveur de dev sur http://localhost:4200 (back attendu sur :8080)
	cd $(FRONT) && npm start

front-mock: ## Serveur de dev avec les mocks MSW (aucun back nécessaire)
	cd $(FRONT) && npm run start:mock

front-test: ## Lance les tests Vitest du front (une fois)
	cd $(FRONT) && npm run test:ci

front-e2e: ## Tests e2e Playwright (navigateur, front en mode mock sur :4300)
	cd $(FRONT) && npm run e2e

front-build: ## Build de production du front
	cd $(FRONT) && npm run build

# ---------------------------------------------------------------------------
##@ Back (Spring, hors Docker — nécessite Java 21)
# ---------------------------------------------------------------------------

back-run: db ## Lance le back sur http://localhost:8080/api (démarre la base si besoin)
	cd $(BACK) && ./mvnw spring-boot:run

back-test: ## Lance les tests du back
	cd $(BACK) && ./mvnw test

back-build: ## Construit le jar du back (sans les tests)
	cd $(BACK) && ./mvnw -DskipTests package

# ---------------------------------------------------------------------------
##@ Qualité
# ---------------------------------------------------------------------------

test: front-test back-test ## Lance tous les tests (front puis back)
