import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { http, HttpResponse } from 'msw';
import { server } from '../../../mocks/node';
import { configurerApplication, connecterEnTantQue, ouvrir } from '../../../testing/navigation';

/** Espace du formateur (lot 5) contre les mocks MSW. */
describe('Page « Mes promos »', () => {
  beforeEach(() => {
    localStorage.clear();
    configurerApplication();
  });

  function boutonsPromo(page: HTMLElement): HTMLButtonElement[] {
    return [...page.querySelectorAll<HTMLButtonElement>('.promo__bouton')];
  }

  it('montre au formateur les seules promos de ses cours', async () => {
    connecterEnTantQue('prof@ecole.fr');

    const { page } = await ouvrir('/mes-promos');

    // Claire Martin n'a de cours qu'avec B3 Dev (B1 Cyber est la promo de Thomas Nguyen).
    expect(boutonsPromo(page).map((b) => b.textContent?.replace(/\s+/g, ' ').trim())).toEqual([
      'B3 Dev 3 élèves, salle 204',
    ]);
  });

  it('déplie une promo pour en voir les élèves, puis la replie', async () => {
    connecterEnTantQue('prof@ecole.fr');
    const { harness, page } = await ouvrir('/mes-promos');
    const bouton = boutonsPromo(page)[0];
    expect(bouton.getAttribute('aria-expanded')).toBe('false');

    bouton.click();
    await harness.fixture.whenStable();

    expect(bouton.getAttribute('aria-expanded')).toBe('true');
    const zone = page.querySelector(`#${bouton.getAttribute('aria-controls')}`)!;
    expect([...zone.querySelectorAll('li')].map((li) => li.textContent?.trim())).toEqual([
      'Durand Alice',
      'Moreau Inès',
      'Petit Bob',
    ]);

    bouton.click();
    await harness.fixture.whenStable();

    expect(bouton.getAttribute('aria-expanded')).toBe('false');
    expect(zone.hasAttribute('hidden')).toBe(true);
  });

  it("indique quand le formateur n'a aucun cours", async () => {
    connecterEnTantQue('prof@ecole.fr');
    server.use(http.get('/api/me/promotions', () => HttpResponse.json([])));

    const { page } = await ouvrir('/mes-promos');

    expect(page.textContent).toContain("Vous n'avez encore aucun cours");
  });

  it('propose de réessayer si les élèves ne se chargent pas', async () => {
    connecterEnTantQue('prof@ecole.fr');
    server.use(
      http.get('/api/me/promotions/:id/eleves', () => new HttpResponse(null, { status: 500 }), {
        once: true,
      }),
    );
    const { harness, page } = await ouvrir('/mes-promos');

    boutonsPromo(page)[0].click();
    await harness.fixture.whenStable();
    expect(page.textContent).toContain("Les élèves n'ont pas pu être chargés.");

    [...page.querySelectorAll('button')]
      .find((b) => b.textContent?.trim() === 'Réessayer')!
      .click();
    await harness.fixture.whenStable();

    expect(page.textContent).toContain('Durand Alice');
  });

  it.each(['admin@ecole.fr', 'alice@ecole.fr'])('renvoie %s vers son accueil', async (mail) => {
    connecterEnTantQue(mail);

    await ouvrir('/mes-promos');

    expect(TestBed.inject(Router).url).toBe('/');
  });
});

describe('Navigation de l’en-tête selon le rôle', () => {
  beforeEach(() => {
    localStorage.clear();
    configurerApplication();
  });

  function liens(page: HTMLElement): (string | null)[][] {
    return [...page.querySelectorAll<HTMLAnchorElement>('.entete__nav a')].map((a) => [
      a.textContent?.trim() ?? null,
      a.getAttribute('aria-current'),
    ]);
  }

  it('propose au formateur ses cours et ses promos, en marquant la page courante', async () => {
    connecterEnTantQue('prof@ecole.fr');

    const { page } = await ouvrir('/mes-promos');

    expect(liens(page)).toEqual([
      ['Mes cours', null],
      ['Mes promos', 'page'],
    ]);
  });

  it("propose l'administration à l'administrateur", async () => {
    connecterEnTantQue('admin@ecole.fr');

    const { page } = await ouvrir('/admin/salles');

    expect(liens(page)).toEqual([['Administration', 'page']]);
  });

  it("n'ajoute aucune navigation pour l'étudiant", async () => {
    connecterEnTantQue('alice@ecole.fr');

    const { page } = await ouvrir('/');

    expect(page.querySelector('.entete__nav')).toBeNull();
  });
});
