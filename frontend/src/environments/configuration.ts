/**
 * Forme commune des fichiers d'environnement. Dans un fichier à part : en mode mock,
 * angular.json remplace environment.ts par environment.mock.ts, qui ne peut donc pas
 * importer son type depuis './environment' (il s'importerait lui-même).
 */
export interface Configuration {
  /** Préfixe de l'API (relayée vers Spring en dev, interceptée par MSW en mode mock). */
  apiUrl: string;
  /**
   * false : la session survit à la fermeture de l'onglet (localStorage).
   * true (mode mock) : une session par onglet, pour être formateur dans un onglet et élève dans un autre.
   */
  jetonParOnglet: boolean;
}
