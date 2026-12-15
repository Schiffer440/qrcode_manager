/**
 * Configuration de l'application. En dev, /api est relayé vers Spring par
 * proxy.conf.mjs (ou intercepté par MSW avec npm run start:mock).
 */
export const environment = {
  apiUrl: '/api',
};
