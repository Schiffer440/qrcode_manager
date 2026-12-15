import { worker } from './browser';
import { activerPartageEntreOnglets } from './data';

/**
 * Démarre l'interception des appels /api dans le navigateur (npm run start:mock).
 * La base de démo est partagée entre les onglets : formateur et élève côte à côte.
 */
export async function demarrerMocks(): Promise<void> {
  activerPartageEntreOnglets();
  await worker.start({ onUnhandledFrame: 'bypass' });
}
