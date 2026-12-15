import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { db } from '../../../mocks/data';
import { feuilleEnSignature, TRACE_VALIDE } from '../../../testing/feuille';
import {
  cliquerSur,
  configurerApplication,
  connecterEnTantQue,
  ouvrir,
} from '../../../testing/navigation';

/** Lignes du tableau : [élève, case cochée ?, texte de la colonne signature]. */
function lignes(page: HTMLElement): [string, boolean | string, string][] {
  return [...page.querySelectorAll('tbody tr')].map((tr) => {
    const caseACocher = tr.querySelector<HTMLInputElement>('input[type="checkbox"]');
    return [
      tr.querySelector('th')!.textContent!.trim(),
      caseACocher ? caseACocher.checked : tr.querySelectorAll('td')[0].textContent!.trim(),
      tr.querySelectorAll('td')[1].textContent!.trim(),
    ];
  });
}

function caseDe(page: HTMLElement, eleve: string): HTMLInputElement {
  return page.querySelector<HTMLInputElement>(`input[aria-label="${eleve} présent"]`)!;
}

describe("Feuille d'émargement (formateur)", () => {
  beforeEach(() => {
    localStorage.clear();
    configurerApplication();
  });

  it('ouvre la feuille : tous les élèves de la promo y sont notés absents', async () => {
    connecterEnTantQue('prof@ecole.fr');
    const { harness, page } = await ouvrir('/cours/1');

    expect(page.querySelector('h1')?.textContent).toBe('Architecture logicielle');
    cliquerSur(page, "Ouvrir la feuille d'émargement");
    await harness.fixture.whenStable();

    expect(lignes(page)).toEqual([
      ['Alice Durand', false, '—'],
      ['Inès Moreau', false, '—'],
      ['Bob Petit', false, '—'],
    ]);
    expect(page.textContent).toContain('0 présent sur 3 élèves');
  });

  it('pointe un élève présent puis envoie la demande de signature', async () => {
    connecterEnTantQue('prof@ecole.fr');
    const { harness, page } = await ouvrir('/cours/1');
    cliquerSur(page, "Ouvrir la feuille d'émargement");
    await harness.fixture.whenStable();

    caseDe(page, 'Alice Durand').click();
    await harness.fixture.whenStable();
    expect(page.textContent).toContain('1 présent sur 3 élèves');

    cliquerSur(page, 'Demander la signature aux présents');
    await harness.fixture.whenStable();

    expect(db.cours[0].signatureDemandeeLe).not.toBeNull();
    expect(lignes(page)[0]).toEqual(['Alice Durand', true, 'En attente']);
    expect(page.querySelector('[aria-current="step"]')?.textContent?.trim()).toBe(
      'Recueillir les signatures',
    );
  });

  it("affiche l'erreur du back si aucun élève n'est présent", async () => {
    connecterEnTantQue('prof@ecole.fr');
    const { harness, page } = await ouvrir('/cours/1');
    cliquerSur(page, "Ouvrir la feuille d'émargement");
    await harness.fixture.whenStable();

    cliquerSur(page, 'Demander la signature aux présents');
    await harness.fixture.whenStable();

    expect(page.querySelector('[role="alert"]')?.textContent).toContain(
      'Notez au moins un élève présent',
    );
  });

  it('montre les signatures reçues et bloque le décochage d’un élève qui a signé', async () => {
    const feuille = feuilleEnSignature(['alice@ecole.fr', 'bob@ecole.fr']);
    Object.assign(feuille[0], { signeLe: new Date().toISOString(), signature: TRACE_VALIDE });
    connecterEnTantQue('prof@ecole.fr');

    const { page } = await ouvrir('/cours/1');

    expect(
      page.querySelector('[aria-label="Signature de Alice Durand"] path')?.getAttribute('d'),
    ).toBe(TRACE_VALIDE);
    expect(caseDe(page, 'Alice Durand').disabled).toBe(true);
    expect(lignes(page)[2]).toEqual(['Bob Petit', true, 'En attente']);
    expect(page.textContent).toContain('2 présents sur 3 élèves, 1 signature');
  });

  it('valide après confirmation : les présents non signés sont annoncés puis notés absents', async () => {
    const feuille = feuilleEnSignature(['alice@ecole.fr', 'bob@ecole.fr']);
    Object.assign(feuille[0], { signeLe: new Date().toISOString(), signature: TRACE_VALIDE });
    connecterEnTantQue('prof@ecole.fr');
    const { harness, page } = await ouvrir('/cours/1');

    cliquerSur(page, 'Valider la feuille');
    await harness.fixture.whenStable();
    expect(page.textContent).toContain(
      '1 élève présent n’a pas signé : Bob Petit. Il sera noté absent.',
    );

    cliquerSur(page, 'Confirmer la validation');
    await harness.fixture.whenStable();

    expect(page.textContent).toContain('Feuille validée le');
    expect(page.querySelectorAll('input[type="checkbox"]')).toHaveLength(0);
    expect(lignes(page).map(([eleve, presence]) => [eleve, presence])).toEqual([
      ['Alice Durand', 'Présent'],
      ['Inès Moreau', 'Absent'],
      ['Bob Petit', 'Absent'],
    ]);
  });

  it("n'affiche pas la feuille d'un autre formateur", async () => {
    connecterEnTantQue('prof2@ecole.fr');

    const { page } = await ouvrir('/cours/1');

    expect(page.querySelector('[role="alert"]')?.textContent).toContain(
      "ce cours n'est pas le vôtre",
    );
    expect(page.querySelector('table')).toBeNull();
  });

  it("renvoie un élève vers l'accueil", async () => {
    connecterEnTantQue('alice@ecole.fr');

    await ouvrir('/cours/1');

    expect(TestBed.inject(Router).url).toBe('/');
  });
});
