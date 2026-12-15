import { expect, test } from '@playwright/test';
import { compterConnexions, jeton, MOT_DE_PASSE, seConnecter } from './outils';

test.describe('Connexion', () => {
  test("demande la connexion dès l'arrivée sur le site", async ({ page }) => {
    await page.goto('/');

    await expect(page).toHaveURL('/connexion');
    await expect(page).toHaveTitle('Connexion | Émargement');
    await expect(page.getByRole('heading', { level: 1, name: 'Connexion' })).toBeVisible();
  });

  test('renvoie aussi vers la connexion depuis une adresse inconnue', async ({ page }) => {
    await page.goto('/une/page/qui/n-existe/pas');

    await expect(page).toHaveURL('/connexion');
  });

  test("signale les champs vides sans appeler l'API", async ({ page }) => {
    const connexions = compterConnexions(page);
    await page.goto('/connexion');

    await page.getByRole('button', { name: 'Se connecter' }).click();

    await expect(page.getByText('Saisissez votre adresse mail.')).toBeVisible();
    await expect(page.getByText('Saisissez votre mot de passe.')).toBeVisible();
    await expect(page.getByLabel('Adresse mail')).toBeFocused();
    await expect(page.getByLabel('Adresse mail')).toHaveAttribute('aria-invalid', 'true');
    expect(connexions()).toBe(0);
  });

  test('refuse un mauvais mot de passe avec un message clair', async ({ page }) => {
    await page.goto('/connexion');
    await page.getByLabel('Adresse mail').fill('prof@ecole.fr');
    await page.getByLabel('Mot de passe', { exact: true }).fill('mauvais-mot-de-passe');

    await page.getByRole('button', { name: 'Se connecter' }).click();

    await expect(page.getByRole('alert')).toHaveText('Mail ou mot de passe incorrect.');
    await expect(page.getByLabel('Mot de passe', { exact: true })).toHaveValue('');
    await expect(page).toHaveURL('/connexion');
    expect(await jeton(page)).toBeNull();
  });

  test('se fait entièrement au clavier', async ({ page, isMobile }) => {
    test.skip(isMobile, 'Parcours clavier : vérifié sur ordinateur.');
    await page.goto('/connexion');
    // goto rend la main au « load », avant qu'Angular n'affiche le formulaire : on attend le champ.
    await expect(page.getByLabel('Adresse mail')).toBeVisible();

    await page.keyboard.press('Tab');
    await expect(page.getByLabel('Adresse mail')).toBeFocused();
    await page.keyboard.type('prof@ecole.fr');
    await page.keyboard.press('Tab');
    await page.keyboard.type(MOT_DE_PASSE);
    await page.keyboard.press('Enter');

    await expect(page).toHaveURL('/');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Bonjour Claire');
  });

  test('permet de vérifier le mot de passe saisi', async ({ page }) => {
    await page.goto('/connexion');
    const champ = page.getByLabel('Mot de passe', { exact: true });
    await champ.fill('secret');

    await page.getByRole('button', { name: 'Afficher' }).click();
    await expect(champ).toHaveAttribute('type', 'text');

    await page.getByRole('button', { name: 'Masquer' }).click();
    await expect(champ).toHaveAttribute('type', 'password');
  });

  test("propose les comptes de démo en mode mock, sans connecter d'office", async ({ page }) => {
    const connexions = compterConnexions(page);
    await page.goto('/connexion');

    await page.getByRole('button', { name: /Claire Martin/ }).click();

    await expect(page.getByLabel('Adresse mail')).toHaveValue('prof@ecole.fr');
    await expect(page.getByLabel('Mot de passe', { exact: true })).toHaveValue(MOT_DE_PASSE);
    await expect(page).toHaveURL('/connexion');
    expect(connexions()).toBe(0);
  });

  test('renvoie un utilisateur déjà connecté vers son accueil', async ({ page }) => {
    await seConnecter(page, 'alice@ecole.fr');

    await page.goto('/connexion');

    await expect(page).toHaveURL('/');
  });

  test('dessine le trait de signature sans animation si on a demandé moins de mouvement', async ({
    page,
  }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await page.goto('/connexion');

    const trait = page.locator('.manifeste__trait path');
    await expect(trait).toHaveCSS('stroke-dashoffset', '0px');
  });
});
