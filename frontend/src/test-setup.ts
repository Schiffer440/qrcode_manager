import { afterAll, afterEach, beforeAll } from 'vitest';
import { resetDb } from './mocks/data';
import { server } from './mocks/node';

// Toute requête HTTP non mockée fait échouer le test : pas d'appel réseau réel caché.
beforeAll(() => server.listen({ onUnhandledFrame: 'error' }));
// Chaque test repart des handlers et des données de départ.
afterEach(() => {
  server.resetHandlers();
  resetDb();
});
afterAll(() => server.close());
