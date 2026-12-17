import { expect, test } from '@playwright/test';
import { jeton, remplacerJeton, seConnecter } from './outils';

test.describe('Accueil', () => {
  test("montre au formateur ses seuls cours du jour, dans l'ordre", async ({ page }) => {
    await seConnecter(page, 'prof@ecole.fr');

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Bonjour Claire');
    const cours = page.getByRole('heading', { level: 3 });
    // Ni le cours de demain (« Revue de code »), ni celui de Thomas Nguyen (« Sécurité des réseaux »).
    await expect(cours).toHaveText(['Architecture logicielle', 'Tests automatisés']);
    await expect(page.getByRole('listitem').first()).toContainText('9 h 00');
    await expect(page.getByRole('listitem').first()).toContainText('Salle 204, B3 Dev');
  });

  test("montre à l'étudiante les seuls cours de sa promo", async ({ page }) => {
    await seConnecter(page, 'chloe@ecole.fr');

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Bonjour Chloé');
    await expect(page.getByRole('heading', { level: 3 })).toHaveText(['Sécurité des réseaux']);
    await expect(page.getByText("une fenêtre s'ouvrira ici pour signer")).toBeVisible();
  });

  test("propose à l'administration ses cinq rubriques", async ({ page }) => {
    await seConnecter(page, 'admin@ecole.fr');

    const rubriques = page.getByRole('navigation', { name: 'Administration' }).getByRole('link');
    await expect(rubriques).toHaveText(['Promos', 'Salles', 'Formateurs', 'Élèves', 'Cours']);
    await expect(page.getByRole('heading', { level: 3 })).toHaveCount(0);
  });

  test('garde la session après un rechargement de la page', async ({ page }) => {
    await seConnecter(page, 'prof@ecole.fr');

    await page.reload();

    await expect(page).toHaveURL('/');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Bonjour Claire');
  });

  test('se déconnecte et ne laisse plus revenir sans se reconnecter', async ({ page }) => {
    await seConnecter(page, 'prof@ecole.fr');

    await page.getByRole('button', { name: 'Se déconnecter' }).click();
    await expect(page).toHaveURL('/connexion');
    expect(await jeton(page)).toBeNull();

    // Ni le bouton « retour » ni l'adresse directe ne rouvrent l'accueil.
    await page.goBack();
    await expect(page).toHaveURL('/connexion');
    await page.goto('/');
    await expect(page).toHaveURL('/connexion');
  });

  test('refuse un jeton falsifié et le supprime', async ({ page }) => {
    await page.goto('/connexion');
    await remplacerJeton(page, 'mock-token-999');

    await page.goto('/');

    await expect(page).toHaveURL('/connexion');
    expect(await jeton(page)).toBeNull();
  });
});
