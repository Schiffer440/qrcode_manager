/**
 * Version par défaut (dev contre le vrai back, et production) : ne fait rien.
 * En configuration « mock », angular.json remplace ce fichier par demarrer.mock.ts,
 * si bien que MSW n'est jamais inclus dans les autres builds.
 */
export async function demarrerMocks(): Promise<void> {}
