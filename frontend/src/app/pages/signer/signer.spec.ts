import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { http, HttpResponse } from 'msw';
import { db } from '../../../mocks/data';
import { server } from '../../../mocks/node';
import { feuilleEnSignature } from '../../../testing/feuille';
import { configurerApplication, connecterEnTantQue, ouvrir } from '../../../testing/navigation';

/** Cours 1 : « Architecture logicielle », promo B3 Dev (Alice, Bob, Inès). */
const COURS = 1;

/** Jeton du QR code que l'ordinateur d'Alice afficherait en ce moment (format du mock). */
function jetonDuQrDAlice(): string {
  const alice = db.comptes.find((c) => c.mail === 'alice@ecole.fr')!;
  return `qr.${COURS}.${alice.id}.${Math.floor(Date.now() / 10_000)}`;
}

/** Laissez-passer remis au téléphone d'Alice après le scan (format du mock). */
function passeDAlice(dureeMs = 60_000): string {
  const alice = db.comptes.find((c) => c.mail === 'alice@ecole.fr')!;
  return `passe.${COURS}.${alice.id}.${Date.now() + dureeMs}`;
}

/** Trace un trait dans la zone de signature. */
function tracer(page: HTMLElement): void {
  const zone = page.querySelector('app-zone-signature svg')!;
  for (const [type, x, y] of [
    ['pointerdown', 10, 20],
    ['pointermove', 80, 60],
    ['pointerup', 80, 60],
  ] as const) {
    zone.dispatchEvent(new MouseEvent(type, { clientX: x, clientY: y, bubbles: true }));
  }
}

function boutonSigner(page: HTMLElement): HTMLButtonElement {
  return [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Signer')!;
}

describe('Scan du QR code de signature sur le téléphone', () => {
  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
    configurerApplication();
    feuilleEnSignature(['alice@ecole.fr']);
  });

  it('demande la connexion, en gardant le chemin de la page de signature', async () => {
    await ouvrir(`/scan?jeton=${encodeURIComponent(jetonDuQrDAlice())}`);

    const url = TestBed.inject(Router).parseUrl(TestBed.inject(Router).url);
    expect(url.root.children['primary'].segments.map((s) => s.path)).toEqual(['connexion']);
    const retour = TestBed.inject(Router).parseUrl(url.queryParams['retour']);
    expect(retour.root.children['primary'].segments.map((s) => s.path)).toEqual([
      'signer',
      String(COURS),
    ]);
    // Le laissez-passer est dans le retour, pas le jeton du QR (expiré avant la fin de la saisie).
    expect(retour.queryParams['passe']).toMatch(/^passe\./);
  });

  it("va droit à la signature quand l'élève est déjà connecté sur le téléphone", async () => {
    connecterEnTantQue('alice@ecole.fr');

    const { page } = await ouvrir(`/scan?jeton=${encodeURIComponent(jetonDuQrDAlice())}`);

    expect(TestBed.inject(Router).url).toMatch(new RegExp(`^/signer/${COURS}\\?passe=`));
    expect(page.querySelector('app-zone-signature')).not.toBeNull();
  });

  it('explique quoi faire quand le QR code a expiré', async () => {
    const alice = db.comptes.find((c) => c.mail === 'alice@ecole.fr')!;
    const { page } = await ouvrir(`/scan?jeton=qr.${COURS}.${alice.id}.1`);

    expect(page.textContent).toContain('Ce QR code a expiré');
    expect(TestBed.inject(Router).url).toMatch(/^\/scan/);
  });

  it('traite un lien sans jeton comme un QR code expiré', async () => {
    const { page } = await ouvrir('/scan');

    expect(page.textContent).toContain('Ce QR code a expiré');
  });

  it("distingue une panne réseau d'un QR code expiré", async () => {
    server.use(http.post('/api/qr-signature/scan', () => HttpResponse.error()));

    const { page } = await ouvrir(`/scan?jeton=${encodeURIComponent(jetonDuQrDAlice())}`);

    expect(page.textContent).toContain("Le QR code n'a pas pu être vérifié");
  });
});

describe('Page de signature sur le téléphone', () => {
  beforeEach(() => {
    localStorage.clear();
    configurerApplication();
  });

  it('signe du doigt, puis invite à reprendre son ordinateur', async () => {
    const lignes = feuilleEnSignature(['alice@ecole.fr']);
    connecterEnTantQue('alice@ecole.fr');
    const { harness, page } = await ouvrir(`/signer/${COURS}?passe=${passeDAlice()}`);

    expect(page.querySelector('h1')?.textContent).toContain("Signez la feuille d'émargement");
    expect(page.textContent).toContain('Architecture logicielle');

    tracer(page);
    await harness.fixture.whenStable();
    boutonSigner(page).click();
    await harness.fixture.whenStable();

    expect(page.querySelector('[role="status"]')?.textContent).toContain(
      'Vous pouvez reprendre votre ordinateur',
    );
    expect(page.querySelector('app-zone-signature')).toBeNull();
    expect(lignes.find((l) => l.etudiant.prenom === 'Alice')!.signature).toBe('M10 20 L80 60');
  });

  it("refuse le lien d'un autre élève", async () => {
    feuilleEnSignature(['alice@ecole.fr', 'bob@ecole.fr']);
    connecterEnTantQue('bob@ecole.fr');

    const { page } = await ouvrir(`/signer/${COURS}?passe=${passeDAlice()}`);

    expect(page.textContent).toContain("Ce lien de signature n'est plus valable");
    expect(page.querySelector('app-zone-signature')).toBeNull();
  });

  it('refuse un lien expiré', async () => {
    feuilleEnSignature(['alice@ecole.fr']);
    connecterEnTantQue('alice@ecole.fr');

    const { page } = await ouvrir(`/signer/${COURS}?passe=${passeDAlice(-1)}`);

    expect(page.textContent).toContain("Ce lien de signature n'est plus valable");
  });

  it('refuse un lien sans laissez-passer', async () => {
    feuilleEnSignature(['alice@ecole.fr']);
    connecterEnTantQue('alice@ecole.fr');

    const { page } = await ouvrir(`/signer/${COURS}`);

    expect(page.textContent).toContain("Ce lien de signature n'est plus valable");
  });

  it('dit quand la signature n’est plus attendue (déjà signée ou feuille fermée)', async () => {
    const lignes = feuilleEnSignature(['alice@ecole.fr']);
    Object.assign(
      lignes.find((l) => l.etudiant.prenom === 'Alice')!,
      {
        signeLe: new Date().toISOString(),
        signature: 'M10 20 L80 60',
      },
    );
    connecterEnTantQue('alice@ecole.fr');

    const { page } = await ouvrir(`/signer/${COURS}?passe=${passeDAlice()}`);

    expect(page.textContent).toContain("Aucune signature n'est attendue de vous pour ce cours");
  });

  it("est réservée aux élèves : un formateur est renvoyé à l'accueil", async () => {
    feuilleEnSignature(['alice@ecole.fr']);
    connecterEnTantQue('prof@ecole.fr');

    await ouvrir(`/signer/${COURS}?passe=${passeDAlice()}`);

    expect(TestBed.inject(Router).url).toBe('/');
  });
});
