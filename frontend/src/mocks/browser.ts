import { setupWorker } from 'msw/browser';
import { handlers } from './handlers';

/** Mocks dans le navigateur (npm run start:mock). */
export const worker = setupWorker(...handlers);
