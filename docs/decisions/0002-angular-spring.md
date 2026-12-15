# 0002 — Angular pour le front, Spring Boot pour le back

- **Statut** : Acceptée (choix de l'équipe)
- **Date** : 2026-12-15

> Les arguments ci-dessous sont un point de départ : à compléter par l'équipe avec ses propres raisons (compétences, envie d'apprendre, etc.).

## Contexte
Application de gestion avec deux rôles, des formulaires, une vue en direct, des règles de droits strictes. L'outil doit être fiable et pouvoir grandir avec le centre de formation.

## Décision
- **Front : Angular 22** (TypeScript strict, composants autonomes, sans zone.js), tests unitaires avec **Vitest** (lanceur par défaut d'Angular depuis la v21).
- **Back : Spring Boot 4 / Java 21** avec Spring Data JPA, Spring Security pour l'authentification et les rôles, Actuator pour la santé.

## Conséquences
- Typage fort de bout en bout ; cadre structurant pour une équipe (injection de dépendances des deux côtés).
- Spring Security couvre nativement l'authentification, les rôles et le hachage des mots de passe.
- Courbe d'apprentissage plus raide qu'un framework minimaliste ; plus de code de structure.
- Les tests JavaScript exigés par le sujet sont portés par le front (Vitest) et les tests de bout en bout (Playwright).

## Alternatives écartées
- **Node/Express pour le back** : une seule langue, mais moins de cadre pour la sécurité et la validation.
- **React ou Vue** : écosystèmes plus légers ; Angular retenu pour son cadre complet (routeur, formulaires, client HTTP, tests).
