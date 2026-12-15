import { setupServer } from 'msw/node';
import { handlers } from './handlers';

/** Mocks dans les tests Vitest (Node + jsdom), démarrés par src/test-setup.ts. */
export const server = setupServer(...handlers);
