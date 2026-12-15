import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { debordeHorizontalement, seConnecter, tracerSignature } from './outils';

/** Règles WCAG 2.1 niveaux A et AA (contrastes, libellés, repères, noms accessibles...). */
async function violationsWcag(page: Page) {
  const { violations } = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  // Résumé lisible en cas d'échec : règle, impact et éléments concernés.
  return violations.map(
    (v) => `${v.id} (${v.impact}) : ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`,
  );
}

test.describe('Accessibilité et mise en page', () => {
  test('page de connexion conforme WCAG AA, y compris avec une erreur affichée', async ({
    page,
  }) => {
    await page.goto('/connexion');
    expect(await violationsWcag(page)).toEqual([]);

    await page.getByRole('button', { name: 'Se connecter' }).click();
    await expect(page.getByText('Saisissez votre adresse mail.')).toBeVisible();
    expect(await violationsWcag(page)).toEqual([]);
  });

  test("page d'accueil conforme WCAG AA", async ({ page }) => {
    await seConnecter(page, 'prof@ecole.fr');
    await expect(page.getByRole('heading', { level: 3 }).first()).toBeVisible();

    expect(await violationsWcag(page)).toEqual([]);
  });

  test('feuille du formateur et fenêtre de signature de l’élève conformes WCAG AA', async ({
    context,
  }) => {
    const claire = await context.newPage();
    await seConnecter(claire, 'prof@ecole.fr');
    await claire.getByRole('button', { name: 'Créer un cours de test' }).click();
    await claire.getByRole('button', { name: "Ouvrir la feuille d'émargement" }).click();
    await claire.getByRole('checkbox', { name: 'Alice Durand présent' }).check();
    await claire.getByRole('button', { name: 'Demander la signature aux présents' }).click();
    await expect(claire.getByRole('cell', { name: 'En attente' })).toBeVisible();
    expect(await violationsWcag(claire)).toEqual([]);

    const alice = await context.newPage();
    await seConnecter(alice, 'alice@ecole.fr');
    await expect(alice.getByRole('dialog')).toBeVisible({ timeout: 10_000 });
    await tracerSignature(alice);
    expect(await violationsWcag(alice)).toEqual([]);
    expect(await debordeHorizontalement(alice)).toBe(false);
  });

  test("aucune page ne défile horizontalement, quel que soit l'écran", async ({ page }) => {
    await page.goto('/connexion');
    expect(await debordeHorizontalement(page)).toBe(false);

    await seConnecter(page, 'chloe@ecole.fr');
    expect(await debordeHorizontalement(page)).toBe(false);
  });
});
