import { expect, test, type Page } from '@playwright/test';
import {
  debordeHorizontalement,
  MOT_DE_PASSE,
  seConnecter,
  tracerSignature,
  violationsWcag,
} from './outils';

/**
 * Déroulé complet d'une feuille d'émargement, avec un onglet par personne (ADR 0009) :
 * la base de démo est partagée entre les onglets, la session est propre à chacun.
 *
 * Claire Martin (formatrice) crée un cours de test pour la promo B3 Dev, note Alice et Bob
 * présents (Inès absente), puis demande les signatures. Alice signe, Bob non.
 * Claire voit la signature arriver en direct, valide : Bob passe absent.
 */
test.describe("Déroulé d'une feuille d'émargement", () => {
  test.describe.configure({ mode: 'serial' });

  test('pointage, demande, signature en direct, validation', async ({ context, isMobile }) => {
    test.skip(isMobile, 'Plusieurs onglets côte à côte : vérifié sur ordinateur.');
    test.slow(); // Attentes de rafraîchissement (3 s côté formateur, 5 s côté élève).

    // ---- Claire crée un cours de test et ouvre sa feuille ----
    const claire = await context.newPage();
    await seConnecter(claire, 'prof@ecole.fr');
    await claire.getByRole('button', { name: 'Créer un cours de test' }).click();
    await expect(claire).toHaveURL(/\/cours\/\d+$/);
    await expect(claire.getByRole('heading', { level: 1 })).toHaveText(
      /^Cours de test de \d+ h \d{2}$/,
    );

    await claire.getByRole('button', { name: "Ouvrir la feuille d'émargement" }).click();
    await expect(claire.getByText('0 présent sur 3 élèves')).toBeVisible();

    // ---- Pointage : Alice et Bob présents, Inès absente ----
    await claire.getByRole('checkbox', { name: 'Alice Durand présent' }).check();
    await claire.getByRole('checkbox', { name: 'Bob Petit présent' }).check();
    await expect(claire.getByText('2 présents sur 3 élèves')).toBeVisible();

    // ---- Avant la demande, Alice n'a rien à signer ----
    const alice = await context.newPage();
    await seConnecter(alice, 'alice@ecole.fr');
    await expect(alice.getByRole('heading', { level: 3, name: /Cours de test/ })).toBeVisible();
    await expect(alice.getByRole('dialog')).toHaveCount(0);

    // ---- Claire demande les signatures ----
    await claire.getByRole('button', { name: 'Demander la signature aux présents' }).click();
    await expect(claire.getByRole('cell', { name: 'En attente' })).toHaveCount(2);

    // ---- Alice (présente) voit la fenêtre s'ouvrir d'elle-même et signe à la souris ----
    const fenetre = alice.getByRole('dialog', { name: "Signez la feuille d'émargement" });
    await expect(fenetre).toBeVisible({ timeout: 10_000 });
    await expect(fenetre).toContainText('Cours de test');
    // Sur ordinateur, le QR code d'abord (ADR 0016) ; elle choisit de signer ici.
    await expect(fenetre.getByRole('img', { name: /QR code à scanner/ })).toBeVisible();
    await fenetre.getByRole('button', { name: 'Signer sur cet ordinateur' }).click();
    await tracerSignature(alice);
    await fenetre.getByRole('button', { name: 'Signer', exact: true }).click();
    await expect(fenetre).toBeHidden();
    await expect(alice.getByRole('status')).toContainText(
      'Signature enregistrée pour Cours de test',
    );

    // ---- Inès (absente) n'a pas de fenêtre, même après un rafraîchissement ----
    const ines = await context.newPage();
    await seConnecter(ines, 'ines@ecole.fr');
    await expect(ines.getByRole('heading', { level: 3, name: /Cours de test/ })).toBeVisible();
    await ines.waitForTimeout(6_000);
    await expect(ines.getByRole('dialog')).toHaveCount(0);

    // ---- Claire voit la signature d'Alice arriver en direct, sans recharger ----
    await expect(claire.getByRole('img', { name: 'Signature de Alice Durand' })).toBeVisible({
      timeout: 10_000,
    });
    await expect(claire.getByText('2 présents sur 3 élèves, 1 signature')).toBeVisible();
    await expect(claire.getByRole('checkbox', { name: 'Alice Durand présent' })).toBeDisabled();

    // ---- Validation : Bob, présent mais sans signature, est annoncé puis noté absent ----
    await claire.getByRole('button', { name: 'Valider la feuille' }).click();
    await expect(
      claire.getByText('1 élève présent n’a pas signé : Bob Petit. Il sera noté absent.'),
    ).toBeVisible();
    await claire.getByRole('button', { name: 'Confirmer la validation' }).click();
    await expect(claire.getByText(/Feuille validée le/)).toBeVisible();
    await expect(ligne(claire, 'Alice Durand')).toContainText('Présent');
    await expect(ligne(claire, 'Bob Petit')).toContainText('Absent');
    await expect(ligne(claire, 'Inès Moreau')).toContainText('Absent');
    await expect(claire.getByRole('checkbox')).toHaveCount(0);

    // ---- La feuille validée est figée, y compris après rechargement ----
    await claire.reload();
    await expect(claire.getByText(/Feuille validée le/)).toBeVisible();
    await expect(ligne(claire, 'Bob Petit')).toContainText('Absent');
  });

  test('signe sur son téléphone en scannant le QR code de son ordinateur', async ({
    context,
    isMobile,
  }) => {
    test.skip(isMobile, "Le QR code n'est affiché que sur ordinateur.");
    test.slow();

    const claire = await context.newPage();
    await seConnecter(claire, 'prof@ecole.fr');
    await claire.getByRole('button', { name: 'Créer un cours de test' }).click();
    await claire.getByRole('button', { name: "Ouvrir la feuille d'émargement" }).click();
    await claire.getByRole('checkbox', { name: 'Alice Durand présent' }).check();
    await claire.getByRole('button', { name: 'Demander la signature aux présents' }).click();
    await expect(claire.getByRole('cell', { name: 'En attente' })).toBeVisible();

    // ---- Sur l'ordinateur d'Alice : le QR code. Son contenu est lu sur la réponse de l'API ----
    const alice = await context.newPage();
    const jetons: string[] = [];
    alice.on('response', async (reponse) => {
      if (
        /\/api\/cours\/\d+\/qr-signature$/.test(new URL(reponse.url()).pathname) &&
        reponse.ok()
      ) {
        jetons.push(((await reponse.json()) as { jeton: string }).jeton);
      }
    });
    await seConnecter(alice, 'alice@ecole.fr');
    const fenetre = alice.getByRole('dialog', { name: "Signez la feuille d'émargement" });
    await expect(fenetre.getByRole('img', { name: /QR code à scanner/ })).toBeVisible({
      timeout: 10_000,
    });
    await expect.poll(() => jetons.length).toBeGreaterThan(0);

    // ---- Le téléphone scanne : connexion obligatoire, puis signature au doigt ----
    // Même contexte (même base de démo) ; la session, elle, est propre à chaque onglet.
    const telephone = await context.newPage();
    await telephone.setViewportSize({ width: 390, height: 844 });
    await telephone.goto(`/scan?jeton=${encodeURIComponent(jetons.at(-1)!)}`);
    await expect(telephone).toHaveURL(/\/connexion\?retour=/);
    await telephone.getByLabel('Adresse mail').fill('alice@ecole.fr');
    await telephone.getByLabel('Mot de passe', { exact: true }).fill(MOT_DE_PASSE);
    await telephone.getByRole('button', { name: 'Se connecter' }).click();
    await expect(telephone).toHaveURL(/\/signer\/\d+\?passe=/);
    await expect(telephone.getByText('Cours de test')).toBeVisible();
    expect(await violationsWcag(telephone)).toEqual([]);
    expect(await debordeHorizontalement(telephone)).toBe(false);
    await tracerSignature(telephone);
    await telephone.getByRole('button', { name: 'Signer', exact: true }).click();
    await expect(telephone.getByRole('status')).toContainText(
      'Vous pouvez reprendre votre ordinateur',
    );

    // ---- L'ordinateur ferme sa fenêtre de lui-même et confirme ----
    await expect(fenetre).toBeHidden({ timeout: 10_000 });
    await expect(alice.getByRole('status')).toContainText(
      'Signature enregistrée pour Cours de test',
    );
    await expect(claire.getByRole('img', { name: 'Signature de Alice Durand' })).toBeVisible({
      timeout: 10_000,
    });
  });

  test('refuse un QR code expiré sur le téléphone', async ({ page }) => {
    await page.goto('/scan?jeton=qr.1.1.1');
    await expect(page.getByText('Ce QR code a expiré')).toBeVisible();
    expect(await violationsWcag(page)).toEqual([]);
  });

  test("la fenêtre de signature d'un élève tient sur un téléphone", async ({ browser }) => {
    const ordinateur = await browser.newContext();
    const claire = await ordinateur.newPage();
    await seConnecter(claire, 'prof@ecole.fr');
    await claire.getByRole('button', { name: 'Créer un cours de test' }).click();
    await claire.getByRole('button', { name: "Ouvrir la feuille d'émargement" }).click();
    await claire.getByRole('checkbox', { name: 'Alice Durand présent' }).check();
    await claire.getByRole('button', { name: 'Demander la signature aux présents' }).click();
    await expect(claire.getByRole('cell', { name: 'En attente' })).toBeVisible();

    // Même base de démo : on reprend le localStorage de l'onglet formateur dans un contexte téléphone.
    const etat = await ordinateur.storageState();
    const telephone = await browser.newContext({ ...test.info().project.use, storageState: etat });
    const alice = await telephone.newPage();
    await alice.setViewportSize({ width: 390, height: 844 });
    await seConnecter(alice, 'alice@ecole.fr');

    const fenetre = alice.getByRole('dialog', { name: "Signez la feuille d'émargement" });
    await expect(fenetre).toBeVisible({ timeout: 10_000 });
    // Déjà sur un téléphone : pas de QR code, la zone de signature directement (ADR 0016).
    await expect(fenetre.getByRole('img', { name: /QR code à scanner/ })).toHaveCount(0);
    await expect(fenetre.getByRole('img', { name: /Zone de signature/ })).toBeVisible();
    await expect(fenetre.getByRole('button', { name: 'Signer', exact: true })).toBeInViewport();
    expect(await alice.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(
      true,
    );

    await ordinateur.close();
    await telephone.close();
  });
});

/** Ligne du tableau de la feuille pour un élève. */
function ligne(page: Page, eleve: string) {
  return page.getByRole('row').filter({ has: page.getByRole('rowheader', { name: eleve }) });
}
