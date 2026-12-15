# Intégration dans le projet qrcode_manager existant

Cette archive est un complément (overlay) pour la structure suivante :

```text
qrcode_manager/
├── front/
├── src/
│   └── main/
│       ├── java/com/example/qrcode_manager/
│       │   └── QrcodeManagerApplication.java  (déjà présent, à conserver)
│       └── resources/application.properties   (déjà présent, à conserver)
├── .env
└── pom.xml                                    (déjà présent, à conserver)
```

## Installation

1. Fais un commit Git ou une copie de sauvegarde.
2. Décompresse cette archive **à la racine** de `qrcode_manager/` (le dossier qui contient `pom.xml`).
3. Accepte la fusion du dossier `src` si Windows/IntelliJ la propose. Les nouveaux packages seront ajoutés sous `src/main/java/com/example/qrcode_manager/`.
4. Ne remplace pas `QrcodeManagerApplication.java`, `application.properties`, `.env` ou `pom.xml` par ceux d'une autre archive.
5. Ajoute au `pom.xml` existant `spring-boot-starter-validation` si cette dépendance n'est pas déjà présente. Aucune dépendance PasswordEncoder n'est nécessaire dans cette variante.
6. Recharge Maven.
7. Dans IntelliJ, marque impérativement `src/main/java` comme **Sources Root** (clic droit sur le dossier → Mark Directory as → Sources Root). Le package de la classe principale doit être `com.example.qrcode_manager`, et sa Main class IntelliJ doit être `com.example.qrcode_manager.QrcodeManagerApplication` (sans `main.java.` devant).
8. Vérifie que les dossiers `controller`, `dto`, `entity`, `exception`, `repository` et `service` sont directement sous `src/main/java/com/example/qrcode_manager/`. Chaque sous-package (`com.example.qrcode_manager.service`, etc.) est normal et correct.
9. Dans `application.properties`, vérifie que Hibernate utilise le bon schéma (`public` ou le schéma réellement utilisé par tes tables).
10. Le fichier `src/main/resources/db/constraints.sql` contient des contraintes d'unicité à appliquer dans Supabase SQL Editor après vérification des doublons et adaptation du schéma.
11. Lance depuis la racine : `./mvnw spring-boot:run` (Windows : `.\mvnw.cmd spring-boot:run`).

## Architecture ajoutée

- `entity/` : entités JPA
- `repository/` : repositories Spring Data
- `service/` : logique métier
- `controller/` : API REST
- `dto/` : objets d'entrée/sortie
- `exception/` : gestion centralisée des erreurs

Le dossier `front/` existant n'est pas modifié.

## Hypothèses et précautions

Le code est aligné sur le dernier diagramme transmis, en supposant les tables/colonnes PostgreSQL en minuscules : `compte`, `promotion`, `salle`, `eleve`, `prof`, `cours`, `emargement`, `emargement_eleve`, avec les noms de clés étrangères visibles sur le diagramme (`compte`, `promotion`, `promo`, `prof`, `salle`, `cours`). Vérifie le schéma et les types réels dans Supabase avant d'exécuter le SQL.

La valeur de mot de passe reçue est enregistrée telle quelle dans `mdp`, conformément au choix actuel de laisser le front préparer cette valeur. Attention : le hachage côté navigateur seul ne remplace pas un vrai mécanisme d’authentification sécurisé ; pour la production, préfère Supabase Auth ou un hachage adaptatif côté serveur. Les endpoints ne sont pas encore protégés par une authentification/autorisation. Ne les expose pas en production avant d'ajouter la sécurité côté serveur.
