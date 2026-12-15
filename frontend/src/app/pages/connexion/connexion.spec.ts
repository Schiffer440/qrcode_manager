import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { http, HttpResponse } from 'msw';
import { MOT_DE_PASSE_DEMO } from '../../../mocks/data';
import { server } from '../../../mocks/node';
import { cliquerSur, configurerApplication, ouvrir, saisir } from '../../../testing/navigation';
import { MODE_DEMO } from '../../demo/mode-demo';
import { modeDemoDeTest } from '../../../testing/demo';

/** Compte les appels à POST /api/auth/login, en laissant le mock répondre normalement. */
function compterConnexions(): () => number {
  let appels = 0;
  server.events.on('request:start', ({ request }) => {
    if (request.method === 'POST' && new URL(request.url).pathname === '/api/auth/login') appels++;
  });
  return () => appels;
}

describe('Page de connexion', () => {
  beforeEach(() => {
    localStorage.clear();
    server.events.removeAllListeners();
  });

  describe('sans comptes de démo (comme en production)', () => {
    beforeEach(() => configurerApplication());

    it('affiche le formulaire et aucun compte de démo', async () => {
      const { page } = await ouvrir('/connexion');

      expect(page.querySelector('h1')?.textContent).toBe('Connexion');
      expect(page.querySelector('input[type="email"]')).not.toBeNull();
      expect(page.textContent).not.toContain('Comptes de démo');
      expect(page.textContent).not.toContain(MOT_DE_PASSE_DEMO);
    });

    it("signale les champs vides sans appeler l'API", async () => {
      const connexions = compterConnexions();
      const { harness, page } = await ouvrir('/connexion');

      cliquerSur(page, 'Se connecter');
      await harness.fixture.whenStable();

      expect(page.textContent).toContain('Saisissez votre adresse mail.');
      expect(page.textContent).toContain('Saisissez votre mot de passe.');
      expect(page.querySelector('#mail')?.getAttribute('aria-invalid')).toBe('true');
      expect(document.activeElement?.id).toBe('mail');
      expect(connexions()).toBe(0);
    });

    it('refuse une adresse mail mal formée', async () => {
      const { harness, page } = await ouvrir('/connexion');

      saisir(page, '#mail', 'prof-ecole.fr');
      saisir(page, '#mot-de-passe', 'x');
      cliquerSur(page, 'Se connecter');
      await harness.fixture.whenStable();

      expect(page.textContent).toContain("Cette adresse mail n'est pas valide.");
    });

    it("connecte le formateur et l'envoie vers l'accueil", async () => {
      const { harness, page } = await ouvrir('/connexion');

      saisir(page, '#mail', ' prof@ecole.fr ');
      saisir(page, '#mot-de-passe', MOT_DE_PASSE_DEMO);
      cliquerSur(page, 'Se connecter');
      await harness.fixture.whenStable();

      expect(TestBed.inject(Router).url).toBe('/');
      expect(harness.routeNativeElement?.textContent).toContain('Bonjour Claire');
    });

    it('revient à la page demandée avant connexion', async () => {
      const { harness, page } = await ouvrir('/connexion?retour=%2F%3Fvue%3Djour');

      saisir(page, '#mail', 'prof@ecole.fr');
      saisir(page, '#mot-de-passe', MOT_DE_PASSE_DEMO);
      cliquerSur(page, 'Se connecter');
      await harness.fixture.whenStable();

      expect(TestBed.inject(Router).url).toBe('/?vue=jour');
    });

    it("n'envoie jamais vers un autre site, même si l'URL de retour le demande", async () => {
      const { harness, page } = await ouvrir('/connexion?retour=%2F%2Fpirate.example');

      saisir(page, '#mail', 'prof@ecole.fr');
      saisir(page, '#mot-de-passe', MOT_DE_PASSE_DEMO);
      cliquerSur(page, 'Se connecter');
      await harness.fixture.whenStable();

      expect(TestBed.inject(Router).url).toBe('/');
    });

    it('affiche un message clair et vide le mot de passe si les identifiants sont faux', async () => {
      const { harness, page } = await ouvrir('/connexion');

      saisir(page, '#mail', 'prof@ecole.fr');
      saisir(page, '#mot-de-passe', 'mauvais');
      cliquerSur(page, 'Se connecter');
      await harness.fixture.whenStable();

      expect(page.querySelector('[role="alert"]')?.textContent).toContain(
        'Mail ou mot de passe incorrect.',
      );
      expect(page.querySelector<HTMLInputElement>('#mot-de-passe')?.value).toBe('');
      expect(page.textContent).not.toContain('Saisissez votre mot de passe.');
      expect(TestBed.inject(Router).url).toBe('/connexion');
    });

    it('distingue une panne du serveur de mauvais identifiants', async () => {
      server.use(http.post('/api/auth/login', () => new HttpResponse(null, { status: 503 })));
      const { harness, page } = await ouvrir('/connexion');

      saisir(page, '#mail', 'prof@ecole.fr');
      saisir(page, '#mot-de-passe', MOT_DE_PASSE_DEMO);
      cliquerSur(page, 'Se connecter');
      await harness.fixture.whenStable();

      expect(page.querySelector('[role="alert"]')?.textContent).toContain(
        'La connexion est momentanément indisponible.',
      );
    });

    it.each([404, 500])(
      'parle de service indisponible, pas de connexion internet, quand le back répond %i',
      async (status) => {
        // Cas réel : back Spring lancé sans la route /api/auth/login (404 « No static resource »).
        server.use(http.post('/api/auth/login', () => new HttpResponse(null, { status })));
        const { harness, page } = await ouvrir('/connexion');

        saisir(page, '#mail', 'prof@ecole.fr');
        saisir(page, '#mot-de-passe', MOT_DE_PASSE_DEMO);
        cliquerSur(page, 'Se connecter');
        await harness.fixture.whenStable();

        const message = page.querySelector('[role="alert"]')?.textContent ?? '';
        expect(message).toContain('momentanément indisponible');
        expect(message).not.toContain('connexion internet');
      },
    );

    it("évoque la connexion internet quand le serveur ne répond pas du tout", async () => {
      server.use(http.post('/api/auth/login', () => HttpResponse.error()));
      const { harness, page } = await ouvrir('/connexion');

      saisir(page, '#mail', 'prof@ecole.fr');
      saisir(page, '#mot-de-passe', MOT_DE_PASSE_DEMO);
      cliquerSur(page, 'Se connecter');
      await harness.fixture.whenStable();

      expect(page.querySelector('[role="alert"]')?.textContent).toContain('Le serveur ne répond pas.');
    });

    it("permet d'afficher le mot de passe saisi", async () => {
      const { harness, page } = await ouvrir('/connexion');
      const champ = page.querySelector<HTMLInputElement>('#mot-de-passe')!;

      expect(champ.type).toBe('password');
      cliquerSur(page, 'Afficher');
      await harness.fixture.whenStable();

      expect(champ.type).toBe('text');
      expect(page.querySelector('.mot-de-passe__bascule')?.getAttribute('aria-pressed')).toBe(
        'true',
      );
    });
  });

  describe('avec comptes de démo (mode mock)', () => {
    let demo: ReturnType<typeof modeDemoDeTest>;
    beforeEach(() => {
      demo = modeDemoDeTest();
      configurerApplication([{ provide: MODE_DEMO, useValue: demo }]);
    });

    it('remplit le formulaire au clic sur un compte, sans se connecter', async () => {
      const connexions = compterConnexions();
      const { harness, page } = await ouvrir('/connexion');

      expect(page.textContent).toContain('Comptes de démo');
      [...page.querySelectorAll<HTMLButtonElement>('.demo__compte')][0].click();
      await harness.fixture.whenStable();

      expect(page.querySelector<HTMLInputElement>('#mail')?.value).toBe('prof@ecole.fr');
      expect(page.querySelector<HTMLInputElement>('#mot-de-passe')?.value).toBe(MOT_DE_PASSE_DEMO);
      expect(connexions()).toBe(0);
    });

    it('remet les données de démo à zéro et le confirme', async () => {
      const { harness, page } = await ouvrir('/connexion');

      cliquerSur(page, 'Réinitialiser les données de démo');
      await harness.fixture.whenStable();

      expect(demo.reinitialisations()).toBe(1);
      expect(page.querySelector('[role="status"]')?.textContent).toContain(
        'Données remises à zéro',
      );
    });
  });
});
