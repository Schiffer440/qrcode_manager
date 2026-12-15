import type { Configuration } from './configuration';

/**
 * Configuration de l'application. En dev, /api est relayé vers Spring par proxy.conf.mjs.
 * En mode mock (npm run start:mock, tests e2e), angular.json la remplace par environment.mock.ts.
 */
export const environment: Configuration = {
  apiUrl: '/api',
  jetonParOnglet: false,
};
