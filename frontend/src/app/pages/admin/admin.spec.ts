import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import type { RouterTestingHarness } from '@angular/router/testing';
import { http, HttpResponse } from 'msw';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { db } from '../../../mocks/data';
import { server } from '../../../mocks/node';
import {
  configurerApplication,
  connecterEnTantQue,
  ouvrir,
  saisir,
} from '../../../testing/navigation';
import { AdministrationService } from '../../core/api/administration.service';
import { EmargementService } from '../../core/api/emargement.service';
import type { EleveImporte } from '../../core/api/models';
import { firstValueFrom } from 'rxjs';

/**
 * Espace d'administration (lot 6), contre les mocks MSW qui reproduisent les règles du back.
 * Vraies routes, guards et intercepteur : seule l'API est simulée.
 */

/** Bouton par son nom accessible (aria-label, sinon texte visible). */
function bouton(page: HTMLElement, nom: string): HTMLButtonElement {
  const trouve = [...page.querySelectorAll('button')].find(
    (b) => (b.getAttribute('aria-label') ?? b.textContent?.trim()) === nom,
  );
  if (!trouve) throw new Error(`Bouton introuvable : ${nom}`);
  return trouve;
}

async function cliquer(
  harness: RouterTestingHarness,
  page: HTMLElement,
  nom: string,
): Promise<void> {
  bouton(page, nom).click();
  await harness.fixture.whenStable();
}

async function envoyer(harness: RouterTestingHarness, page: HTMLElement): Promise<void> {
  page.querySelector<HTMLFormElement>('form.formulaire')!.dispatchEvent(new Event('submit'));
  await harness.fixture.whenStable();
}

function choisir(page: HTMLElement, selecteur: string, valeur: string): void {
  const liste = page.querySelector<HTMLSelectElement>(selecteur);
  if (!liste) throw new Error(`Liste introuvable : ${selecteur}`);
  liste.value = valeur;
  liste.dispatchEvent(new Event('change'));
}

/** Première colonne de chaque ligne de la liste affichée. */
function lignes(page: HTMLElement): string[] {
  return [...page.querySelectorAll('.tableau tbody th')].map((th) => th.textContent!.trim());
}

function texte(page: HTMLElement, selecteur: string): string | undefined {
  return page.querySelector(selecteur)?.textContent?.trim();
}

describe("Espace d'administration", () => {
  beforeEach(() => {
    localStorage.clear();
    configurerApplication();
  });

  describe('accès et onglets', () => {
    it.each(['prof@ecole.fr', 'alice@ecole.fr'])('renvoie %s vers son accueil', async (mail) => {
      connecterEnTantQue(mail);

      await ouvrir('/admin/eleves');

      expect(TestBed.inject(Router).url).toBe('/');
    });

    it("ouvre l'onglet Promos par défaut et le signale comme page courante", async () => {
      connecterEnTantQue('admin@ecole.fr');

      const { page } = await ouvrir('/admin');

      expect(TestBed.inject(Router).url).toBe('/admin/promos');
      const actif = page.querySelector(
        'nav[aria-label="Rubriques de l\'administration"] [aria-current="page"]',
      );
      expect(actif?.textContent?.trim()).toBe('Promos');
      expect(lignes(page)).toEqual(['B1 Cyber', 'B3 Dev']);
    });

    it("garde l'onglet dans l'adresse : un lien mène directement aux salles", async () => {
      connecterEnTantQue('admin@ecole.fr');

      const { page } = await ouvrir('/admin/salles');

      expect(texte(page, 'h2')).toContain('Salles');
      expect(lignes(page)).toEqual(['Salle 101', 'Salle 204']);
    });
  });

  describe('promos', () => {
    beforeEach(() => connecterEnTantQue('admin@ecole.fr'));

    it('affiche la salle attitrée et un lien vers les élèves de chaque promo', async () => {
      const { page } = await ouvrir('/admin/promos');

      const lien = page.querySelector<HTMLAnchorElement>('a[aria-label="3 élèves en B3 Dev"]');
      expect(lien?.getAttribute('href')).toBe('/admin/eleves?promo=1');
      expect(page.textContent).toContain('Salle 204');
    });

    it('crée une promo avec sa salle attitrée et annonce la réussite', async () => {
      const { harness, page } = await ouvrir('/admin/promos');

      await cliquer(harness, page, 'Ajouter une promo');
      saisir(page, '#promo-nom', '  M1 Data ');
      choisir(page, '#promo-salle', '2');
      await envoyer(harness, page);

      expect(texte(page, '.onglet__annonce')).toBe('Ajout effectué : promo M1 Data.');
      expect(lignes(page)).toEqual(['B1 Cyber', 'B3 Dev', 'M1 Data']);
      expect(page.querySelector('form.formulaire')).toBeNull();
    });

    it("signale un nom vide sans appeler l'API", async () => {
      let appels = 0;
      server.use(http.post('/api/promotions', () => (appels++, HttpResponse.json({}))));
      const { harness, page } = await ouvrir('/admin/promos');

      await cliquer(harness, page, 'Ajouter une promo');
      await envoyer(harness, page);

      expect(appels).toBe(0);
      expect(texte(page, '#promo-nom-erreur')).toBe('Saisissez le nom de la promo.');
      expect(page.querySelector('#promo-nom')?.getAttribute('aria-invalid')).toBe('true');
    });

    it('affiche le refus du serveur pour un nom déjà pris', async () => {
      const { harness, page } = await ouvrir('/admin/promos');

      await cliquer(harness, page, 'Ajouter une promo');
      saisir(page, '#promo-nom', 'b3 dev');
      await envoyer(harness, page);

      expect(texte(page, '.formulaire__erreur')).toContain('déjà');
      expect(page.querySelector('form.formulaire')).not.toBeNull();
    });

    it('modifie une promo à partir de ses valeurs actuelles', async () => {
      const { harness, page } = await ouvrir('/admin/promos');

      await cliquer(harness, page, 'Modifier la promo B3 Dev');
      expect(page.querySelector<HTMLInputElement>('#promo-nom')?.value).toBe('B3 Dev');
      expect(page.querySelector<HTMLSelectElement>('#promo-salle')?.value).toBe('1');
      saisir(page, '#promo-nom', 'B3 Développement');
      await envoyer(harness, page);

      expect(texte(page, '.onglet__annonce')).toBe(
        'Modifications enregistrées : promo B3 Développement.',
      );
      expect(lignes(page)).toContain('B3 Développement');
    });

    it("demande confirmation avant de supprimer, et affiche le refus d'une promo qui a des élèves", async () => {
      const { harness, page } = await ouvrir('/admin/promos');

      await cliquer(harness, page, 'Supprimer la promo B3 Dev');
      expect(page.textContent).toContain('Supprimer la promo B3 Dev ?');
      await cliquer(harness, page, 'Confirmer la suppression');

      expect(texte(page, '.onglet__erreur')).toContain('Des élèves sont inscrits dans cette promo');
      expect(lignes(page)).toContain('B3 Dev');
    });

    it("n'efface rien quand on annule la suppression", async () => {
      const { harness, page } = await ouvrir('/admin/promos');

      await cliquer(harness, page, 'Supprimer la promo B1 Cyber');
      await cliquer(harness, page, 'Annuler');

      expect(page.textContent).not.toContain('Supprimer la promo B1 Cyber ?');
      expect(db.promotions.map((p) => p.nom)).toContain('B1 Cyber');
    });

    it('supprime une promo vide', async () => {
      db.promotions.push({ id: 50, nom: 'Vide' });
      const { harness, page } = await ouvrir('/admin/promos');

      await cliquer(harness, page, 'Supprimer la promo Vide');
      await cliquer(harness, page, 'Confirmer la suppression');

      expect(texte(page, '.onglet__annonce')).toBe('Suppression effectuée : promo Vide.');
      expect(lignes(page)).toEqual(['B1 Cyber', 'B3 Dev']);
    });

    it('filtre la liste sans tenir compte des accents ni de la casse, et compte les résultats', async () => {
      db.promotions.push({ id: 50, nom: 'Élite Réseaux' });
      const { harness, page } = await ouvrir('/admin/promos');

      saisir(page, '#recherche-promos', 'elite');
      await harness.fixture.whenStable();

      expect(lignes(page)).toEqual(['Élite Réseaux']);
      expect(texte(page, '.onglet__nombre')).toBe('(1 sur 3)');
    });

    it('propose de réessayer si la liste ne se charge pas', async () => {
      server.use(
        http.get('/api/promotions', () => new HttpResponse(null, { status: 500 }), { once: true }),
      );
      const { harness, page } = await ouvrir('/admin/promos');

      expect(page.textContent).toContain("Les promos n'ont pas pu être chargées.");
      await cliquer(harness, page, 'Réessayer');

      expect(lignes(page)).toEqual(['B1 Cyber', 'B3 Dev']);
    });

    it('renvoie vers la connexion si la session expire', async () => {
      server.use(http.get('/api/promotions', () => new HttpResponse(null, { status: 401 })));

      await ouvrir('/admin/promos');

      expect(TestBed.inject(Router).url).toBe('/connexion');
    });
  });

  describe('salles', () => {
    beforeEach(() => connecterEnTantQue('admin@ecole.fr'));

    it('indique de quelles promos chaque salle est la salle attitrée', async () => {
      const { page } = await ouvrir('/admin/salles');

      const salle204 = [...page.querySelectorAll('.tableau tbody tr')].find((tr) =>
        tr.textContent?.includes('Salle 204'),
      );
      expect(salle204?.textContent).toContain('B3 Dev');
    });

    it.each([
      ['', 'Saisissez le numéro de la salle.'],
      ['2a', 'Un nombre entier, sans lettres.'],
      ['0', 'Un numéro entre 1 et 99999.'],
    ])('refuse le numéro « %s »', async (numero, message) => {
      const { harness, page } = await ouvrir('/admin/salles');

      await cliquer(harness, page, 'Ajouter une salle');
      saisir(page, '#salle-numero', numero);
      await envoyer(harness, page);

      expect(texte(page, '#salle-numero-erreur')).toBe(message);
    });

    it('crée une salle', async () => {
      const { harness, page } = await ouvrir('/admin/salles');

      await cliquer(harness, page, 'Ajouter une salle');
      saisir(page, '#salle-numero', ' 305 ');
      await envoyer(harness, page);

      expect(lignes(page)).toEqual(['Salle 101', 'Salle 204', 'Salle 305']);
    });

    it('affiche le refus de supprimer une salle où des cours ont lieu', async () => {
      const { harness, page } = await ouvrir('/admin/salles');

      await cliquer(harness, page, 'Supprimer la salle 204');
      await cliquer(harness, page, 'Confirmer la suppression');

      expect(texte(page, '.onglet__erreur')).toContain('Des cours ont lieu dans cette salle');
    });
  });

  describe('formateurs', () => {
    beforeEach(() => connecterEnTantQue('admin@ecole.fr'));

    it('crée un formateur avec un mot de passe généré, qui peut ensuite se connecter', async () => {
      const { harness, page } = await ouvrir('/admin/formateurs');

      await cliquer(harness, page, 'Ajouter un formateur');
      saisir(page, '#formateur-prenom', 'Léa');
      saisir(page, '#formateur-nom', 'Bernard');
      saisir(page, '#formateur-mail', 'lea.bernard@ecole.fr');
      await cliquer(harness, page, 'Générer');
      const motDePasse = page.querySelector<HTMLInputElement>('#formateur-mot-de-passe')!.value;
      await envoyer(harness, page);

      expect(motDePasse).toMatch(/^[A-Za-z2-9]{12}$/);
      expect(texte(page, '.onglet__annonce')).toBe('Ajout effectué : Léa Bernard.');
      expect(lignes(page)).toEqual(['Bernard Léa', 'Martin Claire', 'Nguyen Thomas']);
      const compte = db.comptes.find((c) => c.mail === 'lea.bernard@ecole.fr')!;
      expect(db.motsDePasse[compte.id]).toBe(motDePasse);
    });

    it('exige un mot de passe à la création', async () => {
      const { harness, page } = await ouvrir('/admin/formateurs');

      await cliquer(harness, page, 'Ajouter un formateur');
      saisir(page, '#formateur-prenom', 'Léa');
      saisir(page, '#formateur-nom', 'Bernard');
      saisir(page, '#formateur-mail', 'pas-un-mail');
      await envoyer(harness, page);

      expect(texte(page, '#formateur-mail-erreur')).toBe("Cette adresse mail n'est pas valide.");
      expect(texte(page, '#formateur-mot-de-passe-erreur')).toContain('mot de passe provisoire');
    });

    it("prévient avant l'envoi qu'un mot de passe accentué dépasse la limite de BCrypt", async () => {
      const { harness, page } = await ouvrir('/admin/formateurs');

      await cliquer(harness, page, 'Ajouter un formateur');
      saisir(page, '#formateur-mot-de-passe', 'é'.repeat(40));
      await envoyer(harness, page);

      expect(texte(page, '#formateur-mot-de-passe-erreur')).toBe(
        'Mot de passe trop long : les lettres accentuées comptent double.',
      );
    });

    it('garde le mot de passe actuel quand le champ reste vide à la modification', async () => {
      let corps: unknown;
      server.use(
        http.put('/api/profs/:id', async ({ request }) => {
          corps = await request.json();
          return HttpResponse.json({
            id: 1,
            nom: 'Martin',
            prenom: 'Claire',
            mail: 'prof@ecole.fr',
          });
        }),
      );
      const { harness, page } = await ouvrir('/admin/formateurs');

      await cliquer(harness, page, 'Modifier Claire Martin');
      expect(page.textContent).toContain('Laissez vide pour garder le mot de passe actuel.');
      await envoyer(harness, page);

      expect(corps).toEqual({
        nom: 'Martin',
        prenom: 'Claire',
        mail: 'prof@ecole.fr',
        motDePasse: null,
      });
    });

    it('marque le champ refusé par le serveur', async () => {
      server.use(
        http.post('/api/profs', () =>
          HttpResponse.json(
            { status: 400, title: 'Données invalides', champs: { mail: 'invalide' } },
            { status: 400 },
          ),
        ),
      );
      const { harness, page } = await ouvrir('/admin/formateurs');

      await cliquer(harness, page, 'Ajouter un formateur');
      saisir(page, '#formateur-prenom', 'Léa');
      saisir(page, '#formateur-nom', 'Bernard');
      saisir(page, '#formateur-mail', 'lea@ecole.fr');
      saisir(page, '#formateur-mot-de-passe', 'motdepasse');
      await envoyer(harness, page);

      expect(texte(page, '#formateur-mail-erreur')).toContain('refusée par le serveur');
      expect(texte(page, '.formulaire__erreur')).toContain('Certains champs ont été refusés');
    });
  });

  describe('élèves', () => {
    beforeEach(() => connecterEnTantQue('admin@ecole.fr'));

    it("filtre par promo depuis l'adresse, et le filtre suit le choix dans la liste", async () => {
      const { harness, page } = await ouvrir('/admin/eleves?promo=2');

      expect(lignes(page)).toEqual(['Leroy Chloé']);
      expect(texte(page, '.onglet__nombre')).toBe('(1 sur 4)');

      choisir(page, '#filtre-promo', '1');
      await harness.fixture.whenStable();

      expect(TestBed.inject(Router).url).toBe('/admin/eleves?promo=1');
      expect(lignes(page)).toEqual(['Durand Alice', 'Moreau Inès', 'Petit Bob']);
    });

    it('propose la promo du filtre pour un nouvel élève', async () => {
      const { harness, page } = await ouvrir('/admin/eleves?promo=2');

      await cliquer(harness, page, 'Ajouter un élève');

      expect(page.querySelector<HTMLSelectElement>('#eleve-promo')?.value).toBe('2');
    });

    it('change un élève de promo', async () => {
      const { harness, page } = await ouvrir('/admin/eleves');

      await cliquer(harness, page, 'Modifier Alice Durand');
      choisir(page, '#eleve-promo', '2');
      await envoyer(harness, page);

      expect(db.comptes.find((c) => c.mail === 'alice@ecole.fr')?.promotion?.nom).toBe('B1 Cyber');
    });

    it("affiche le refus de supprimer un élève présent sur une feuille d'émargement", async () => {
      connecterEnTantQue('prof@ecole.fr');
      await firstValueFrom(TestBed.inject(EmargementService).ouvrir(1));
      connecterEnTantQue('admin@ecole.fr');
      const { harness, page } = await ouvrir('/admin/eleves');

      await cliquer(harness, page, 'Supprimer Alice Durand');
      await cliquer(harness, page, 'Confirmer la suppression');

      expect(texte(page, '.onglet__erreur')).toContain("feuille d'émargement");
    });
  });

  /**
   * Import : l'appel d'API est remplacé ici, car dans Vitest fetch ne sait pas envoyer un File de
   * jsdom. Les règles du mock sont testées dans administration.service.spec.ts, le parcours complet
   * dans e2e/administration.e2e.ts (vrai navigateur).
   */
  describe('import CSV', () => {
    beforeEach(() => connecterEnTantQue('admin@ecole.fr'));

    function choisirFichier(page: HTMLElement, fichier: File): void {
      const champ = page.querySelector<HTMLInputElement>('#import-fichier')!;
      Object.defineProperty(champ, 'files', { value: [fichier], configurable: true });
      champ.dispatchEvent(new Event('change'));
    }

    async function importer(harness: RouterTestingHarness, page: HTMLElement): Promise<void> {
      page.querySelector<HTMLFormElement>('.import form')!.dispatchEvent(new Event('submit'));
      await harness.fixture.whenStable();
    }

    it('demande une promo et un fichier avant tout envoi', async () => {
      const espion = vi.spyOn(TestBed.inject(AdministrationService), 'importerEleves');
      const { harness, page } = await ouvrir('/admin/eleves');

      await importer(harness, page);

      expect(espion).not.toHaveBeenCalled();
      expect(texte(page, '#import-promo-erreur')).toBe('Choisissez la promo des élèves.');
      expect(texte(page, '#import-fichier-erreur')).toBe('Choisissez un fichier CSV.');
    });

    it('envoie le fichier pour la promo du filtre et affiche les mots de passe une fois', async () => {
      const importes: EleveImporte[] = [
        {
          id: 90,
          nom: 'Roux',
          prenom: 'Zoé',
          mail: 'zoe@ecole.fr',
          promotion: { id: 2, nom: 'B1 Cyber' },
          motDePasseProvisoire: 'Abcdefgh2345',
        },
      ];
      const espion = vi
        .spyOn(TestBed.inject(AdministrationService), 'importerEleves')
        .mockReturnValue(of(importes));
      const { harness, page } = await ouvrir('/admin/eleves?promo=2');
      const fichier = new File(['nom;prenom;mail'], 'promo.csv', { type: 'text/csv' });

      choisirFichier(page, fichier);
      await importer(harness, page);

      expect(espion).toHaveBeenCalledWith(2, fichier);
      expect(texte(page, '.import h4')).toBe('Import réussi : 1 élève créé en B1 Cyber.');
      expect(page.textContent).toContain('Abcdefgh2345');
      expect(page.textContent).toContain('ne seront plus affichés');
    });

    it('liste les lignes à corriger quand le fichier est refusé', async () => {
      vi.spyOn(TestBed.inject(AdministrationService), 'importerEleves').mockReturnValue(
        throwError(
          () =>
            new HttpErrorResponse({
              status: 400,
              error: {
                status: 400,
                title: 'Fichier refusé',
                detail: "2 lignes sont à corriger : aucun élève n'a été créé.",
                lignes: [
                  { ligne: 3, message: 'Le nom est vide.' },
                  {
                    ligne: 5,
                    message: 'Le mail bob@ecole.fr est déjà utilisé par un autre compte.',
                  },
                ],
              },
            }),
        ),
      );
      const { harness, page } = await ouvrir('/admin/eleves?promo=1');

      choisirFichier(page, new File(['x'], 'promo.csv'));
      await importer(harness, page);

      const items = [...page.querySelectorAll('.import__lignes li')].map((li) =>
        li.textContent?.trim(),
      );
      expect(items).toEqual([
        'Ligne 3 : Le nom est vide.',
        'Ligne 5 : Le mail bob@ecole.fr est déjà utilisé par un autre compte.',
      ]);
      expect(page.textContent).toContain("aucun élève n'a été créé");
    });

    it('refuse un fichier de plus de 256 Ko sans l’envoyer', async () => {
      const espion = vi.spyOn(TestBed.inject(AdministrationService), 'importerEleves');
      const { harness, page } = await ouvrir('/admin/eleves?promo=1');

      choisirFichier(page, new File(['x'.repeat(256 * 1024 + 1)], 'gros.csv'));
      await importer(harness, page);

      expect(espion).not.toHaveBeenCalled();
      expect(texte(page, '#import-fichier-erreur')).toContain('256 Ko');
    });
  });
});
