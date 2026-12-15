import { expect, type Page } from '@playwright/test';
import { MOT_DE_PASSE_DEMO } from '../src/mocks/data';

/** Mot de passe commun des comptes de démo (src/mocks/data.ts), réexporté pour les tests. */
export const MOT_DE_PASSE = MOT_DE_PASSE_DEMO;

/** Clé du jeton (src/app/core/auth/token-store.ts). */
const CLE_JETON = 'emargement.token';

/**
 * Jeton de session de l'onglet. En mode mock, il est dans le sessionStorage (un jeton par onglet,
 * voir environment.mock.ts) ; en production, dans le localStorage.
 */
export function jeton(page: Page): Promise<string | null> {
  return page.evaluate((cle) => sessionStorage.getItem(cle), CLE_JETON);
}

export function remplacerJeton(page: Page, valeur: string): Promise<void> {
  return page.evaluate(([cle, v]) => sessionStorage.setItem(cle, v), [CLE_JETON, valeur] as const);
}

/** Se connecte par le formulaire, comme un utilisateur, et attend l'accueil. */
export async function seConnecter(
  page: Page,
  mail: string,
  motDePasse = MOT_DE_PASSE,
): Promise<void> {
  await page.goto('/connexion');
  await page.getByLabel('Adresse mail').fill(mail);
  await page.getByLabel('Mot de passe', { exact: true }).fill(motDePasse);
  await page.getByRole('button', { name: 'Se connecter' }).click();
  await expect(page).toHaveURL('/');
}

/** Compte les requêtes POST /api/auth/login envoyées par la page (même interceptées par MSW). */
export function compterConnexions(page: Page): () => number {
  let appels = 0;
  page.on('request', (requete) => {
    if (requete.method() === 'POST' && new URL(requete.url()).pathname === '/api/auth/login')
      appels++;
  });
  return () => appels;
}

/** Vrai si la page défile horizontalement (contenu plus large que l'écran). */
export async function debordeHorizontalement(page: Page): Promise<boolean> {
  return page.evaluate(
    () => document.documentElement.scrollWidth > document.documentElement.clientWidth,
  );
}

/** Trace une signature à la souris (ou au doigt) dans la zone de signature affichée. */
export async function tracerSignature(page: Page): Promise<void> {
  const zone = page.getByRole('img', { name: /Zone de signature/ });
  const cadre = await zone.boundingBox();
  if (!cadre) throw new Error('Zone de signature invisible');
  const point = (fx: number, fy: number) =>
    [cadre.x + cadre.width * fx, cadre.y + cadre.height * fy] as const;
  await page.mouse.move(...point(0.1, 0.7));
  await page.mouse.down();
  for (const [fx, fy] of [
    [0.25, 0.3],
    [0.4, 0.75],
    [0.55, 0.35],
    [0.75, 0.7],
    [0.9, 0.4],
  ] as const) {
    await page.mouse.move(...point(fx, fy), { steps: 5 });
  }
  await page.mouse.up();
}
