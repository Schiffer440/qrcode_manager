import { worker } from './browser';

/** Démarre l'interception des appels /api dans le navigateur (npm run start:mock). */
export async function demarrerMocks(): Promise<void> {
  await worker.start({ onUnhandledFrame: 'bypass' });
}
