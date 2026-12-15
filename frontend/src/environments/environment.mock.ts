import type { Configuration } from './configuration';

/**
 * Configuration du mode mock : remplace environment.ts via angular.json.
 * Une session par onglet (sessionStorage) : un onglet formateur et un onglet élève côte à côte,
 * qui partagent la même base de démo (voir src/mocks/data.ts).
 */
export const environment: Configuration = {
  apiUrl: '/api',
  jetonParOnglet: true,
};
