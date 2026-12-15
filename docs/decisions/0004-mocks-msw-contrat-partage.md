# 0004 — Mocks MSW et contrat d'API partagé

- **Statut** : Acceptée
- **Date** : 2026-12-15

## Contexte
Le front et le back sont développés en parallèle sur 4 après-midis. Le front ne peut pas attendre que le back soit prêt, et ses tests ne doivent pas dépendre d'un serveur réel.

## Décision
- Le contrat d'API est écrit en TypeScript (`frontend/src/app/core/api/models.ts`) et décrit dans `docs/api.md`.
- **MSW** (Mock Service Worker) fournit un faux back en mémoire qui applique les mêmes règles que le vrai (rôles, 401/403, jeton QR, signature).
- Les **mêmes handlers** servent dans le navigateur (`npm run start:mock`) et dans les tests Vitest. Une requête non mockée fait échouer un test.
- MSW n'est jamais inclus dans le build de production (remplacement de fichier par la configuration `mock` d'Angular).

## Conséquences
- Le front avance et se teste sans back ; la démo peut tourner sur les mocks si le back a un problème.
- Les mocks interceptent au niveau réseau : le vrai code (HttpClient, intercepteurs) est exécuté, ce qui rend les tests plus fiables qu'un service simulé.
- Il faut tenir les mocks à jour avec le contrat (rôle de l'agent `architecte-contrat`).

## Alternatives écartées
- **`HttpTestingController` d'Angular seul** : utile pour les tests unitaires, mais inutilisable pour développer l'interface sans back.
- **json-server** : ne sait pas reproduire les règles métier (droits, jetons) ni servir aux tests.
