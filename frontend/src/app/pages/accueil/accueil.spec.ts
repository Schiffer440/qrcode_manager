import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { RouterTestingHarness } from '@angular/router/testing';
import { Router } from '@angular/router';
import { http, HttpResponse } from 'msw';
import { db } from '../../../mocks/data';
import { server } from '../../../mocks/node';
import { modeDemoDeTest } from '../../../testing/demo';
import { feuilleEnSignature } from '../../../testing/feuille';
import { MODE_DEMO } from '../../demo/mode-demo';
import { FORMAT_TELEPHONE } from '../../shared/appareil/format-telephone';
import { QrCode } from '../../shared/qr-code/qr-code';
import { INTERVALLE_QR_MS } from './qr-signature';
import { INTERVALLE_DEMANDES_MS } from './accueil';
import {
  cliquerSur,
  configurerApplication,
  connecterEnTantQue,
  ouvrir,
} from '../../../testing/navigation';

/** Intitulés des cours affichés, dans l'ordre. */
function intitules(page: HTMLElement): string[] {
  return [...page.querySelectorAll('.cours__intitule')].map((h) => h.textContent!.trim());
}

describe("Page d'accueil", () => {
  beforeEach(() => {
    localStorage.clear();
    configurerApplication();
  });

  it("salue le formateur et liste ses seuls cours du jour, dans l'ordre", async () => {
    connecterEnTantQue('prof@ecole.fr');

    const { page } = await ouvrir('/');

    expect(page.querySelector('h1')?.textContent).toBe('Bonjour Claire');
    expect(page.textContent).toContain('Vos cours du jour');
    // Ni le cours de demain, ni celui d'un autre formateur.
    expect(intitules(page)).toEqual(['Architecture logicielle', 'Tests automatisés']);
    expect(page.textContent).toContain('Salle 204, B3 Dev');
  });

  it("montre à l'étudiant les cours de sa promo uniquement", async () => {
    connecterEnTantQue('chloe@ecole.fr');

    const { page } = await ouvrir('/');

    expect(intitules(page)).toEqual(['Sécurité des réseaux']);
    expect(page.textContent).toContain("une fenêtre s'ouvrira ici pour signer");
  });

  it("propose à l'administration ses rubriques, sans interroger les cours", async () => {
    connecterEnTantQue('admin@ecole.fr');
    let appelsCours = 0;
    server.use(http.get('/api/cours', () => (appelsCours++, HttpResponse.json([]))));

    const { page } = await ouvrir('/');

    const liens = [...page.querySelectorAll<HTMLAnchorElement>('.rubriques a')];
    expect(liens.map((a) => [a.textContent?.trim(), a.getAttribute('href')])).toEqual([
      ['Promos', '/admin/promos'],
      ['Salles', '/admin/salles'],
      ['Formateurs', '/admin/formateurs'],
      ['Élèves', '/admin/eleves'],
      ['Cours', '/admin/cours'],
    ]);
    expect(page.querySelector('.cours')).toBeNull();
    expect(appelsCours).toBe(0);
  });

  it("indique quand il n'y a aucun cours", async () => {
    connecterEnTantQue('prof@ecole.fr');
    server.use(http.get('/api/cours', () => HttpResponse.json([])));

    const { page } = await ouvrir('/');

    expect(page.textContent).toContain("Aucun cours aujourd'hui.");
  });

  it('propose de réessayer si les cours ne se chargent pas', async () => {
    connecterEnTantQue('prof@ecole.fr');
    server.use(
      http.get('/api/cours', () => new HttpResponse(null, { status: 500 }), { once: true }),
    );
    const { harness, page } = await ouvrir('/');

    expect(page.textContent).toContain("Les cours n'ont pas pu être chargés.");
    cliquerSur(page, 'Réessayer');
    await harness.fixture.whenStable();

    expect(intitules(page)).toEqual(['Architecture logicielle', 'Tests automatisés']);
  });

  it('renvoie vers la connexion si la session expire pendant la visite', async () => {
    connecterEnTantQue('prof@ecole.fr');
    server.use(http.get('/api/cours', () => new HttpResponse(null, { status: 401 })));

    await ouvrir('/');

    expect(TestBed.inject(Router).url).toBe('/connexion');
    expect(localStorage.getItem('emargement.token')).toBeNull();
  });

  it('se déconnecte et revient à la connexion', async () => {
    connecterEnTantQue('alice@ecole.fr');
    const { harness, page } = await ouvrir('/');

    cliquerSur(page, 'Se déconnecter');
    await harness.fixture.whenStable();

    expect(TestBed.inject(Router).url).toBe('/connexion');
    expect(localStorage.getItem('emargement.token')).toBeNull();
  });

  describe('formateur', () => {
    it('mène chaque cours à sa feuille et indique où elle en est', async () => {
      feuilleEnSignature(['alice@ecole.fr']);
      connecterEnTantQue('prof@ecole.fr');

      const { page } = await ouvrir('/');

      const lien = page.querySelector<HTMLAnchorElement>('a.cours__lien');
      expect(lien?.textContent).toBe('Architecture logicielle');
      expect(lien?.getAttribute('href')).toBe('/cours/1');
      expect(page.querySelector('.cours__etat')?.textContent?.trim()).toBe('Signatures en cours');
    });

    it("n'affiche pas le bouton de cours de test hors mode démo", async () => {
      connecterEnTantQue('prof@ecole.fr');

      const { page } = await ouvrir('/');

      expect(page.textContent).not.toContain('Créer un cours de test');
    });
  });
});

describe("Page d'accueil en mode démo", () => {
  beforeEach(() => {
    localStorage.clear();
    configurerApplication([{ provide: MODE_DEMO, useValue: modeDemoDeTest() }]);
  });

  it('crée un cours de test et ouvre sa feuille', async () => {
    connecterEnTantQue('prof@ecole.fr');
    const { harness, page } = await ouvrir('/');

    cliquerSur(page, 'Créer un cours de test');
    await harness.fixture.whenStable();

    const cree = db.cours.at(-1)!;
    expect(cree.nomCours).toBe('Cours de test');
    expect(TestBed.inject(Router).url).toBe(`/cours/${cree.id}`);
  });
});

describe("Page d'accueil : signature de l'élève", () => {
  beforeEach(() => {
    localStorage.clear();
    configurerApplication();
  });

  /** Trace un trait dans la zone de signature de la fenêtre. */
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

  /** URL encodée dans le QR code affiché, celle qu'ouvrira le téléphone. */
  function urlDuQr(harness: RouterTestingHarness): URL {
    const qr = harness.fixture.debugElement.query(By.directive(QrCode));
    expect(qr).not.toBeNull();
    return new URL((qr.componentInstance as QrCode).texte());
  }

  it("propose d'abord le QR code sur ordinateur, puis signe à la souris", async () => {
    feuilleEnSignature(['alice@ecole.fr']);
    connecterEnTantQue('alice@ecole.fr');
    const { harness, page } = await ouvrir('/');

    const fenetre = page.querySelector('dialog');
    expect(fenetre?.hasAttribute('open')).toBe(true);
    expect(fenetre?.textContent).toContain('Architecture logicielle');
    expect(fenetre?.querySelector('app-qr-code svg path')?.getAttribute('d')).toMatch(/^M\d/);
    expect(page.querySelector('app-zone-signature')).toBeNull();

    cliquerSur(page, 'Signer sur cet ordinateur');
    await harness.fixture.whenStable();
    expect(page.querySelector('app-qr-code')).toBeNull();
    expect(document.activeElement?.textContent?.trim()).toBe('Signer avec mon téléphone');

    tracer(page);
    await harness.fixture.whenStable();
    cliquerSur(page, 'Signer');
    await harness.fixture.whenStable();

    expect(page.querySelector('dialog')).toBeNull();
    expect(page.querySelector('[role="status"]')?.textContent).toContain(
      'Signature enregistrée pour Architecture logicielle',
    );
    const ligne = db.emargements[1].find((l) => l.etudiant.prenom === 'Alice')!;
    expect(ligne.signature).toBe('M10 20 L80 60');
  });

  it('demande de tracer la signature avant de signer', async () => {
    feuilleEnSignature(['alice@ecole.fr']);
    connecterEnTantQue('alice@ecole.fr');
    const { harness, page } = await ouvrir('/');
    cliquerSur(page, 'Signer sur cet ordinateur');
    await harness.fixture.whenStable();

    cliquerSur(page, 'Signer');
    await harness.fixture.whenStable();

    expect(page.querySelector('dialog [role="alert"]')?.textContent).toContain(
      'Tracez votre signature',
    );
    expect(db.emargements[1].find((l) => l.etudiant.prenom === 'Alice')!.signeLe).toBeNull();
  });

  it("n'ouvre rien pour un élève noté absent", async () => {
    feuilleEnSignature(['alice@ecole.fr']);
    connecterEnTantQue('bob@ecole.fr');

    const { page } = await ouvrir('/');

    expect(page.querySelector('dialog')).toBeNull();
    expect(page.textContent).not.toContain('Votre signature est attendue');
  });

  it('laisse signer plus tard, avec un rappel sur la page', async () => {
    feuilleEnSignature(['alice@ecole.fr']);
    connecterEnTantQue('alice@ecole.fr');
    const { harness, page } = await ouvrir('/');

    cliquerSur(page, 'Plus tard');
    await harness.fixture.whenStable();
    expect(page.querySelector('dialog')).toBeNull();
    expect(page.textContent).toContain(
      'Votre signature est attendue pour Architecture logicielle.',
    );

    cliquerSur(page, 'Signer maintenant');
    await harness.fixture.whenStable();
    expect(page.querySelector('dialog')?.hasAttribute('open')).toBe(true);
  });
  it('change le QR code toutes les 10 secondes, et il mène à la page de scan', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    try {
      feuilleEnSignature(['alice@ecole.fr']);
      connecterEnTantQue('alice@ecole.fr');
      const { harness } = await ouvrir('/');

      const premiere = urlDuQr(harness);
      expect(premiere.origin).toBe(location.origin);
      expect(premiere.pathname).toBe('/scan');
      expect(premiere.searchParams.get('jeton')).toBeTruthy();

      await vi.advanceTimersByTimeAsync(INTERVALLE_QR_MS);
      await harness.fixture.whenStable();
      const seconde = urlDuQr(harness);
      expect(seconde.pathname).toBe('/scan');
      expect(seconde.searchParams.get('jeton')).not.toBe(premiere.searchParams.get('jeton'));
    } finally {
      vi.useRealTimers();
    }
  });

  it('ferme la fenêtre et confirme quand l’élève a signé sur son téléphone', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    try {
      const lignes = feuilleEnSignature(['alice@ecole.fr']);
      connecterEnTantQue('alice@ecole.fr');
      const { harness, page } = await ouvrir('/');
      expect(page.querySelector('dialog')).not.toBeNull();

      // Signature faite depuis le téléphone (même base de démo).
      const alice = lignes.find((l) => l.etudiant.prenom === 'Alice')!;
      Object.assign(alice, { signeLe: new Date().toISOString(), signature: 'M10 20 L80 60' });

      await vi.advanceTimersByTimeAsync(INTERVALLE_DEMANDES_MS);
      await harness.fixture.whenStable();

      expect(page.querySelector('dialog')).toBeNull();
      expect(page.querySelector('[role="status"]')?.textContent).toContain(
        'Signature enregistrée pour Architecture logicielle',
      );
    } finally {
      vi.useRealTimers();
    }
  });
});

describe("Page d'accueil : signature de l'élève sur téléphone", () => {
  beforeEach(() => {
    localStorage.clear();
    configurerApplication([{ provide: FORMAT_TELEPHONE, useValue: true }]);
  });

  it('montre directement la zone de signature, sans QR code ni changement d’appareil', async () => {
    feuilleEnSignature(['alice@ecole.fr']);
    connecterEnTantQue('alice@ecole.fr');

    const { page } = await ouvrir('/');

    expect(page.querySelector('dialog app-zone-signature')).not.toBeNull();
    expect(page.querySelector('app-qr-code')).toBeNull();
    const boutons = [...page.querySelectorAll('dialog button')].map((b) => b.textContent?.trim());
    expect(boutons).toEqual(['Plus tard', 'Signer']);
  });
});
