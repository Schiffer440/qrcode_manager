/**
 * Proxy du serveur de dev Angular : /api → back Spring.
 * Évite le CORS en dev. Dans Docker, API_PROXY_TARGET vaut http://backend:8080.
 */
export default {
  '/api': {
    target: process.env.API_PROXY_TARGET ?? 'http://localhost:8080',
    secure: false,
    changeOrigin: true,
  },
};
