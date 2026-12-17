import AxeBuilder from '@axe-core/playwright';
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

/**
 * Défauts d'alignement des saisies (input, select) visibles dans le contenu principal.
 *
 * Un champ = sa saisie + son libellé (<label for>) ; son bloc est le plus petit ancêtre qui contient
 * les deux. Deux blocs de même parent qui se chevauchent verticalement sont sur la même rangée :
 * leurs saisies doivent avoir le même haut et la même hauteur, même si un seul des champs a un
 * texte d'aide ou une erreur en dessous. Chaque saisie doit aussi avoir la police du texte
 * (les select gardent sinon la police du système).
 *
 * Renvoie une description lisible de chaque défaut ; une liste vide si tout est aligné.
 */
export function saisiesMalAlignees(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const policeTexte = getComputedStyle(document.body).fontFamily;
    const problemes: string[] = [];

    const champs = [
      ...document.querySelectorAll<HTMLInputElement | HTMLSelectElement>('main input, main select'),
    ]
      .filter(
        (saisie) =>
          saisie.checkVisibility() &&
          !['checkbox', 'radio', 'file', 'hidden'].includes(saisie.type) &&
          (saisie.labels?.length ?? 0) > 0,
      )
      .map((saisie) => {
        const libelle = saisie.labels![0];
        let bloc = saisie.parentElement!;
        while (!bloc.contains(libelle)) bloc = bloc.parentElement!;
        return {
          nom: libelle.textContent!.trim(),
          saisie,
          bloc,
          cadreBloc: bloc.getBoundingClientRect(),
          cadre: saisie.getBoundingClientRect(),
        };
      });

    for (const champ of champs) {
      if (getComputedStyle(champ.saisie).fontFamily !== policeTexte) {
        problemes.push(`« ${champ.nom} » : police différente du texte`);
      }
    }

    // Rangées : blocs de même parent qui se chevauchent verticalement.
    const rangees: (typeof champs)[] = [];
    for (const champ of [...champs].sort((a, b) => a.cadreBloc.top - b.cadreBloc.top)) {
      const rangee = rangees.find(
        (r) =>
          r[0].bloc.parentElement === champ.bloc.parentElement &&
          champ.cadreBloc.top < Math.max(...r.map((c) => c.cadreBloc.bottom)),
      );
      if (rangee) rangee.push(champ);
      else rangees.push([champ]);
    }

    for (const rangee of rangees) {
      const [reference, ...autres] = rangee;
      for (const champ of autres) {
        const ecartHaut = Math.abs(champ.cadre.top - reference.cadre.top);
        const ecartHauteur = Math.abs(champ.cadre.height - reference.cadre.height);
        if (ecartHaut > 1 || ecartHauteur > 1) {
          problemes.push(
            `« ${champ.nom} » (haut ${Math.round(champ.cadre.top)}, hauteur ${Math.round(champ.cadre.height)})` +
              ` n'est pas aligné sur « ${reference.nom} »` +
              ` (haut ${Math.round(reference.cadre.top)}, hauteur ${Math.round(reference.cadre.height)})`,
          );
        }
      }
    }
    return problemes;
  });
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

/** Violations des règles WCAG 2.1 niveaux A et AA (contrastes, libellés, repères, noms accessibles...). */
export async function violationsWcag(page: Page): Promise<string[]> {
  const { violations } = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  // Résumé lisible en cas d'échec : règle, impact et éléments concernés.
  return violations.map(
    (v) => `${v.id} (${v.impact}) : ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`,
  );
}
