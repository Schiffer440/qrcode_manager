import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { debordeHorizontalement, saisiesMalAlignees, seConnecter, tracerSignature } from './outils';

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

  test("espace d'administration conforme WCAG AA, formulaires et refus affichés compris", async ({
    page,
  }) => {
    await seConnecter(page, 'admin@ecole.fr');
    expect(await violationsWcag(page)).toEqual([]);

    for (const [chemin, ajouter] of [
      ['/admin/promos', 'Ajouter une promo'],
      ['/admin/salles', 'Ajouter une salle'],
      ['/admin/formateurs', 'Ajouter un formateur'],
      ['/admin/eleves', 'Ajouter un élève'],
      ['/admin/cours', 'Planifier un cours'],
    ] as const) {
      await page.goto(chemin);
      await expect(page.getByRole('table').first()).toBeVisible();
      expect(await violationsWcag(page), chemin).toEqual([]);
      expect(await debordeHorizontalement(page), chemin).toBe(false);

      // Formulaire ouvert, envoyé vide : erreurs affichées
      await page.getByRole('button', { name: ajouter }).click();
      await page.getByRole('button', { name: 'Enregistrer' }).click();
      await expect(page.locator('[aria-invalid="true"]').first()).toBeVisible();
      expect(await violationsWcag(page), `${chemin} (formulaire)`).toEqual([]);
      expect(await debordeHorizontalement(page), `${chemin} (formulaire)`).toBe(false);
    }

    // Confirmation de suppression puis refus du serveur
    await page.goto('/admin/promos');
    await page.getByRole('button', { name: 'Supprimer la promo B3 Dev' }).click();
    expect(await violationsWcag(page)).toEqual([]);
    await page.getByRole('button', { name: 'Confirmer la suppression' }).click();
    await expect(page.getByRole('alert').filter({ hasText: 'Des élèves' })).toBeVisible();
    expect(await violationsWcag(page)).toEqual([]);
  });

  /*
   * Régression : un texte d'aide ou une erreur sous un seul champ d'une rangée étirait la saisie
   * voisine (formulaire de promo) ou décalait les filtres (onglet Cours), et les select n'avaient
   * pas la police du texte.
   */
  test("les champs d'une même rangée de l'administration sont alignés, aide et erreurs comprises", async ({
    page,
  }) => {
    await seConnecter(page, 'admin@ecole.fr');

    for (const [chemin, ajouter] of [
      ['/admin/promos', 'Ajouter une promo'],
      ['/admin/salles', 'Ajouter une salle'],
      ['/admin/formateurs', 'Ajouter un formateur'],
      ['/admin/eleves', 'Ajouter un élève'],
      ['/admin/cours', 'Planifier un cours'],
    ] as const) {
      await page.goto(chemin);
      await expect(page.getByRole('table').first()).toBeVisible();
      expect(await saisiesMalAlignees(page), `${chemin} (filtres)`).toEqual([]);

      await page.getByRole('button', { name: ajouter }).click();
      await expect(page.getByRole('button', { name: 'Enregistrer' })).toBeVisible();
      expect(await saisiesMalAlignees(page), `${chemin} (formulaire)`).toEqual([]);

      await page.getByRole('button', { name: 'Enregistrer' }).click();
      await expect(page.locator('[aria-invalid="true"]').first()).toBeVisible();
      expect(await saisiesMalAlignees(page), `${chemin} (formulaire en erreur)`).toEqual([]);
    }
  });

  test('page « Mes promos » du formateur conforme WCAG AA, promo dépliée', async ({ page }) => {
    await seConnecter(page, 'prof@ecole.fr');
    await page.goto('/mes-promos');
    await page.getByRole('button', { name: /B3 Dev/ }).click();
    await expect(page.getByRole('list', { name: 'Élèves de B3 Dev' })).toBeVisible();

    expect(await violationsWcag(page)).toEqual([]);
    expect(await debordeHorizontalement(page)).toBe(false);
  });

  test("aucune page ne défile horizontalement, quel que soit l'écran", async ({ page }) => {
    await page.goto('/connexion');
    expect(await debordeHorizontalement(page)).toBe(false);

    await seConnecter(page, 'chloe@ecole.fr');
    expect(await debordeHorizontalement(page)).toBe(false);
  });
});
