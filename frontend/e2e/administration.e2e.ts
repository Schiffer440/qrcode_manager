import { expect, test, type Page } from '@playwright/test';
import { seConnecter } from './outils';

/**
 * Parcours de l'administration (ADR 0012), en mode mock : une salle, une promo qui l'a pour salle
 * attitrée, un formateur, puis une promo entière importée depuis un vrai fichier CSV. Les comptes
 * créés se connectent ensuite avec leur mot de passe provisoire. Puis la planification d'un cours (ADR 0013).
 */

const CSV_PROMO =
  '\uFEFFNom;Prénom;E-mail\r\nRoux;Zoé;zoe.roux@ecole.fr\r\nBlanc;Hugo;hugo.blanc@ecole.fr\r\n';

async function ongletActif(page: Page, libelle: string): Promise<void> {
  await page
    .getByRole('navigation', { name: "Rubriques de l'administration" })
    .getByRole('link', { name: libelle })
    .click();
  await expect(page.getByRole('heading', { level: 2, name: new RegExp(libelle) })).toBeVisible();
}

async function seDeconnecter(page: Page): Promise<void> {
  await page.getByRole('button', { name: 'Se déconnecter' }).click();
  await expect(page).toHaveURL('/connexion');
}

test.describe('Administration', () => {
  test('crée une salle, une promo, un formateur et importe des élèves qui peuvent se connecter', async ({
    page,
  }) => {
    await seConnecter(page, 'admin@ecole.fr');
    await page.getByRole('link', { name: 'Salles' }).click();
    await expect(page).toHaveURL('/admin/salles');

    // Salle
    await page.getByRole('button', { name: 'Ajouter une salle' }).click();
    await page.getByLabel('Numéro de la salle').fill('305');
    await page.getByRole('button', { name: 'Enregistrer' }).click();
    await expect(page.getByRole('status')).toHaveText('Ajout effectué : salle 305.');
    await expect(page.getByRole('rowheader', { name: 'Salle 305' })).toBeVisible();

    // Promo, avec la nouvelle salle comme salle attitrée
    await ongletActif(page, 'Promos');
    await page.getByRole('button', { name: 'Ajouter une promo' }).click();
    await page.getByLabel('Nom de la promo').fill('M1 Data');
    await page.getByLabel('Salle attitrée').selectOption({ label: 'Salle 305' });
    await page.getByRole('button', { name: 'Enregistrer' }).click();
    const ligneM1 = page.getByRole('row', { name: /M1 Data/ });
    await expect(ligneM1).toContainText('Salle 305');
    await expect(ligneM1).toContainText('0 élève');

    // Formateur
    await ongletActif(page, 'Formateurs');
    await page.getByRole('button', { name: 'Ajouter un formateur' }).click();
    await page.getByLabel('Prénom').fill('Léa');
    await page.getByLabel('Nom', { exact: true }).fill('Bernard');
    await page.getByLabel('Adresse mail').fill('lea.bernard@ecole.fr');
    await page.getByLabel('Mot de passe provisoire').fill('provisoire-lea');
    await page.getByRole('button', { name: 'Enregistrer' }).click();
    await expect(page.getByRole('status')).toHaveText('Ajout effectué : Léa Bernard.');

    // Import d'une promo entière, avec le lien « 0 élève » de la promo comme point d'entrée
    await ongletActif(page, 'Promos');
    await page.getByRole('link', { name: '0 élève en M1 Data' }).click();
    await expect(page).toHaveURL(/\/admin\/eleves\?promo=\d+/);
    await expect(page.getByLabel('Promo des élèves')).toHaveValue(/.+/);
    await page.getByLabel('Fichier CSV').setInputFiles({
      name: 'm1-data.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(CSV_PROMO, 'utf-8'),
    });
    await page.getByRole('button', { name: 'Importer les élèves' }).click();
    await expect(
      page.getByRole('heading', { name: /Import réussi : 2 élèves créés en M1 Data/ }),
    ).toBeVisible();
    await expect(page.getByRole('rowheader', { name: 'Roux Zoé' }).first()).toBeVisible();
    const motDePasseZoe = (
      await page
        .getByRole('table', { name: 'Élèves créés et leur mot de passe provisoire' })
        .getByRole('row', { name: /Roux Zoé/ })
        .getByRole('cell')
        .last()
        .textContent()
    )?.trim();
    expect(motDePasseZoe).toMatch(/^[A-Za-z2-9]{12}$/);

    // Fichier des identifiants, prêt pour Excel
    const telechargement = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Télécharger les identifiants (CSV)' }).click();
    const fichier = await telechargement;
    expect(fichier.suggestedFilename()).toBe('identifiants-M1-Data.csv');
    const contenu = await fichier.createReadStream().then(async (flux) => {
      const morceaux: Buffer[] = [];
      for await (const morceau of flux) morceaux.push(morceau as Buffer);
      return Buffer.concat(morceaux).toString('utf-8');
    });
    expect(
      contenu.startsWith('\uFEFF"nom";"prenom";"mail";"promo";"mot de passe provisoire"'),
    ).toBe(true);
    expect(contenu).toContain(`"Roux";"Zoé";"zoe.roux@ecole.fr";"M1 Data";"${motDePasseZoe}"`);

    // Les comptes créés se connectent avec leur mot de passe provisoire
    await seDeconnecter(page);
    await seConnecter(page, 'lea.bernard@ecole.fr', 'provisoire-lea');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Bonjour Léa');
    await seDeconnecter(page);
    await seConnecter(page, 'zoe.roux@ecole.fr', motDePasseZoe!);
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Bonjour Zoé');
  });

  test("refuse un fichier d'import dont une ligne est à corriger, sans créer personne", async ({
    page,
  }) => {
    await seConnecter(page, 'admin@ecole.fr');
    await page.goto('/admin/eleves?promo=1');
    await page.getByLabel('Fichier CSV').setInputFiles({
      name: 'erreurs.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from('nom;prenom;mail\nValide;Ligne;valide@ecole.fr\n;Sans nom;pas-un-mail\n'),
    });
    await page.getByRole('button', { name: 'Importer les élèves' }).click();

    await expect(
      page.getByRole('alert').filter({ hasText: "aucun élève n'a été créé" }),
    ).toBeVisible();
    await expect(page.getByRole('listitem').filter({ hasText: 'Ligne 3 :' })).toHaveText(
      "Ligne 3 : Le mail n'est pas valide, le nom est vide.",
    );
    await expect(page.getByRole('rowheader', { name: 'Valide Ligne' })).toHaveCount(0);
  });

  test('affiche le refus du serveur quand une suppression ferait perdre des données', async ({
    page,
  }) => {
    await seConnecter(page, 'admin@ecole.fr');
    await page.goto('/admin/promos');

    await page.getByRole('button', { name: 'Supprimer la promo B3 Dev' }).click();
    await expect(page.getByRole('button', { name: 'Confirmer la suppression' })).toBeFocused();
    await page.getByRole('button', { name: 'Confirmer la suppression' }).click();

    await expect(
      page.getByRole('alert').filter({ hasText: 'Des élèves sont inscrits' }),
    ).toBeVisible();
    await expect(page.getByRole('rowheader', { name: 'B3 Dev' })).toBeVisible();
  });

  test("se fait au clavier : le formulaire s'ouvre sur son premier champ et signale les erreurs", async ({
    page,
  }) => {
    await seConnecter(page, 'admin@ecole.fr');
    await page.goto('/admin/formateurs');

    await page.getByRole('button', { name: 'Ajouter un formateur' }).focus();
    await page.keyboard.press('Enter');
    await expect(page.getByLabel('Prénom')).toBeFocused();
    await page.getByRole('button', { name: 'Enregistrer' }).focus();
    await page.keyboard.press('Enter');

    await expect(page.getByLabel('Prénom')).toBeFocused();
    await expect(page.getByLabel('Prénom')).toHaveAttribute('aria-invalid', 'true');
    await expect(page.getByText('Saisissez le prénom.')).toBeVisible();
  });

  test('planifie un cours pour une formatrice, qui le voit dans ses cours du jour', async ({
    page,
  }) => {
    await seConnecter(page, 'admin@ecole.fr');
    await page.goto('/admin/promos');
    await ongletActif(page, 'Cours');
    await expect(page).toHaveURL('/admin/cours');

    await page.getByRole('button', { name: 'Planifier un cours' }).click();
    const formulaire = page.getByRole('form', { name: 'Nouveau cours' });
    await formulaire.getByLabel('Nom du cours').fill('Atelier Docker');
    // Jour proposé : aujourd'hui. Créneau qui chevauche « Architecture logicielle » (9 h 00 à 12 h 30, salle 204).
    await formulaire.getByLabel('Heure de début').fill('11:00');
    await formulaire.getByLabel('Heure de fin').fill('12:00');
    await formulaire.getByLabel('Promo').selectOption({ label: 'B3 Dev' });
    // La salle attitrée de la promo est proposée.
    await expect(formulaire.getByLabel('Salle', { exact: true })).toHaveValue('1');
    await formulaire.getByLabel('Formateur').selectOption({ label: 'Claire Martin' });
    await formulaire.getByRole('button', { name: 'Enregistrer' }).click();
    await expect(
      formulaire.getByRole('alert').filter({ hasText: 'La salle 204 est déjà occupée' }),
    ).toHaveText('La salle 204 est déjà occupée de 9 h 00 à 12 h 30 (Architecture logicielle).');

    // Créneau libre, après les cours de la journée.
    await formulaire.getByLabel('Heure de début').fill('18:00');
    await formulaire.getByLabel('Heure de fin').fill('19:30');
    await formulaire.getByRole('button', { name: 'Enregistrer' }).click();
    await expect(page.getByRole('status')).toHaveText(/^Ajout effectué : cours Atelier Docker du /);
    const ligne = page.getByRole('row', { name: /Atelier Docker/ });
    await expect(ligne).toContainText('18 h 00 – 19 h 30');
    await expect(ligne).toContainText('Claire Martin');

    // La formatrice le voit dans ses cours du jour, sans pouvoir en planifier elle-même.
    await seDeconnecter(page);
    await seConnecter(page, 'prof@ecole.fr');
    await expect(page.getByRole('heading', { level: 3, name: 'Atelier Docker' })).toBeVisible();
  });

  for (const mail of ['prof@ecole.fr', 'alice@ecole.fr']) {
    test(`n'est pas accessible à ${mail}`, async ({ page }) => {
      await seConnecter(page, mail);
      await page.goto('/admin/eleves');
      await expect(page).toHaveURL('/');
      await expect(page.getByRole('link', { name: 'Administration' })).toHaveCount(0);
    });
  }
});

test.describe('Espace formateur', () => {
  test('montre au formateur ses promos et leurs élèves', async ({ page }) => {
    await seConnecter(page, 'prof@ecole.fr');
    await page.getByRole('link', { name: 'Mes promos' }).click();
    await expect(page).toHaveURL('/mes-promos');

    const promo = page.getByRole('button', { name: /B3 Dev/ });
    await expect(page.getByRole('button', { name: /B1 Cyber/ })).toHaveCount(0);
    await expect(promo).toHaveAttribute('aria-expanded', 'false');
    await promo.click();

    await expect(promo).toHaveAttribute('aria-expanded', 'true');
    await expect(
      page.getByRole('list', { name: 'Élèves de B3 Dev' }).getByRole('listitem'),
    ).toHaveText(['Durand Alice', 'Moreau Inès', 'Petit Bob']);
  });
});
