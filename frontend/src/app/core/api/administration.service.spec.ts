import {
  HttpClient,
  HttpErrorResponse,
  provideHttpClient,
  withFetch,
  withInterceptors,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom, type Observable } from 'rxjs';
import { db } from '../../../mocks/data';
import { tokenPour } from '../../../mocks/handlers';
import { authInterceptor } from '../auth/auth.interceptor';
import { TokenStore } from '../auth/token-store';
import { AdministrationService } from './administration.service';
import { EmargementService } from './emargement.service';
import type { EleveImporte, LoginResponse, ProblemDetail } from './models';

/**
 * Espace d'administration contre les mocks MSW, qui reproduisent les règles du back
 * (AdministrationControllerTest et ImportElevesControllerTest côté Spring).
 */

function connecter(mail: string): void {
  const compte = db.comptes.find((c) => c.mail === mail)!;
  TestBed.inject(TokenStore).set(tokenPour(compte));
}

/** Erreur HTTP renvoyée par l'appel (le test échoue si l'appel réussit). */
async function echec(appel: Observable<unknown>): Promise<HttpErrorResponse> {
  const resultat = await firstValueFrom(appel).then(
    () => null,
    (e: unknown) => e,
  );
  expect(resultat).toBeInstanceOf(HttpErrorResponse);
  return resultat as HttpErrorResponse;
}

function corpsErreur(erreur: HttpErrorResponse): ProblemDetail {
  return erreur.error as ProblemDetail;
}

describe('AdministrationService (contre les mocks MSW)', () => {
  let service: AdministrationService;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withFetch(), withInterceptors([authInterceptor]))],
    });
    service = TestBed.inject(AdministrationService);
  });

  async function seConnecterAvec(mail: string, motDePasse: string): Promise<number> {
    TestBed.inject(TokenStore).clear();
    return firstValueFrom(
      TestBed.inject(HttpClient).post<LoginResponse>('/api/auth/login', { mail, motDePasse }),
    ).then(
      () => 200,
      (e: HttpErrorResponse) => e.status,
    );
  }

  describe('droits', () => {
    it.each(['prof@ecole.fr', 'alice@ecole.fr'])(
      'refuse toute modification et la liste des comptes à %s (403)',
      async (mail) => {
        connecter(mail);

        for (const appel of [
          service.creerPromotion({ nom: 'Pirate', salleId: null }),
          service.supprimerSalle(1),
          service.profs(),
          service.eleves(),
          service.creerProf({
            nom: 'P',
            prenom: 'P',
            mail: 'p@ecole.fr',
            motDePasse: 'motdepasse',
          }),
          service.supprimerEleve(2),
        ]) {
          expect((await echec(appel)).status).toBe(403);
        }
        expect(db.promotions.map((p) => p.nom)).not.toContain('Pirate');
      },
    );

    it('laisse tout compte connecté lire les promos et les salles', async () => {
      connecter('alice@ecole.fr');

      await expect(firstValueFrom(service.promotions())).resolves.toHaveLength(2);
      await expect(firstValueFrom(service.salles())).resolves.toHaveLength(2);
    });

    it('refuse sans être connecté (401)', async () => {
      expect((await echec(service.promotions())).status).toBe(401);
    });
  });

  describe('promos', () => {
    beforeEach(() => connecter('admin@ecole.fr'));

    it('liste les promos par ordre alphabétique avec leur salle attitrée et leur effectif', async () => {
      const promos = await firstValueFrom(service.promotions());

      expect(promos).toEqual([
        { id: 2, nom: 'B1 Cyber', salle: { id: 2, numero: 101 }, nombreEleves: 1 },
        { id: 1, nom: 'B3 Dev', salle: { id: 1, numero: 204 }, nombreEleves: 3 },
      ]);
    });

    it('crée une promo sans tenir compte des espaces autour du nom', async () => {
      const promo = await firstValueFrom(service.creerPromotion({ nom: '  M1 Data ', salleId: 2 }));

      expect(promo).toMatchObject({ nom: 'M1 Data', salle: { numero: 101 }, nombreEleves: 0 });
    });

    it('refuse un nom déjà pris, quelle que soit la casse (409)', async () => {
      const erreur = await echec(service.creerPromotion({ nom: 'b3 dev', salleId: null }));

      expect(erreur.status).toBe(409);
      expect(corpsErreur(erreur).detail).toContain('déjà');
    });

    it('refuse un nom vide avec le détail du champ (400)', async () => {
      const erreur = await echec(service.creerPromotion({ nom: '  ', salleId: null }));

      expect(erreur.status).toBe(400);
      expect(corpsErreur(erreur).champs).toHaveProperty('nom');
    });

    it('refuse une salle attitrée inconnue (400)', async () => {
      const erreur = await echec(service.creerPromotion({ nom: 'M1', salleId: 999 }));

      expect(erreur.status).toBe(400);
    });

    it('renomme une promo et le nom suit sur les comptes et les cours', async () => {
      await firstValueFrom(
        service.modifierPromotion(1, { nom: 'B3 Développement', salleId: null }),
      );

      const alice = db.comptes.find((c) => c.mail === 'alice@ecole.fr')!;
      expect(alice.promotion?.nom).toBe('B3 Développement');
      expect(db.cours.find((c) => c.id === 1)?.promotion.nom).toBe('B3 Développement');
      const promos = await firstValueFrom(service.promotions());
      expect(promos.find((p) => p.id === 1)?.salle).toBeNull();
    });

    it('refuse de supprimer une promo qui a des élèves (409)', async () => {
      expect((await echec(service.supprimerPromotion(1))).status).toBe(409);
    });

    it('supprime une promo vide', async () => {
      const promo = await firstValueFrom(service.creerPromotion({ nom: 'Vide', salleId: null }));

      await firstValueFrom(service.supprimerPromotion(promo.id));

      const promos = await firstValueFrom(service.promotions());
      expect(promos.map((p) => p.id)).not.toContain(promo.id);
    });

    it('renvoie 404 pour une promo inconnue', async () => {
      expect((await echec(service.supprimerPromotion(999))).status).toBe(404);
    });
  });

  describe('salles', () => {
    beforeEach(() => connecter('admin@ecole.fr'));

    it('liste les salles par numéro croissant', async () => {
      const salles = await firstValueFrom(service.salles());

      expect(salles.map((s) => s.numero)).toEqual([101, 204]);
    });

    it.each([0, -3, 100_000, 1.5])('refuse le numéro %s (400)', async (numero) => {
      expect((await echec(service.creerSalle({ numero }))).status).toBe(400);
    });

    it('refuse un numéro déjà pris (409)', async () => {
      expect((await echec(service.creerSalle({ numero: 204 }))).status).toBe(409);
    });

    it('refuse de supprimer une salle où des cours ont lieu (409)', async () => {
      expect((await echec(service.supprimerSalle(1))).status).toBe(409);
    });

    it('supprimer une salle attitrée la retire de la promo, sans supprimer la promo', async () => {
      const salle = await firstValueFrom(service.creerSalle({ numero: 305 }));
      const promo = await firstValueFrom(service.creerPromotion({ nom: 'M2', salleId: salle.id }));

      await firstValueFrom(service.supprimerSalle(salle.id));

      const promos = await firstValueFrom(service.promotions());
      expect(promos.find((p) => p.id === promo.id)?.salle).toBeNull();
    });
  });

  describe('formateurs', () => {
    beforeEach(() => connecter('admin@ecole.fr'));

    it('crée un formateur qui peut se connecter avec son mot de passe provisoire', async () => {
      const prof = await firstValueFrom(
        service.creerProf({
          nom: 'Bernard',
          prenom: 'Léa',
          mail: 'Lea.Bernard@ecole.fr',
          motDePasse: 'provisoire1',
        }),
      );

      expect(prof).toEqual({
        id: prof.id,
        nom: 'Bernard',
        prenom: 'Léa',
        mail: 'lea.bernard@ecole.fr',
      });
      expect(await seConnecterAvec('lea.bernard@ecole.fr', 'provisoire1')).toBe(200);
      expect(await seConnecterAvec('lea.bernard@ecole.fr', 'demo1234')).toBe(401);
    });

    it('liste les formateurs par nom, sans mot de passe', async () => {
      const profs = await firstValueFrom(service.profs());

      expect(profs.map((p) => p.nom)).toEqual(['Martin', 'Nguyen']);
      expect(Object.keys(profs[0]).sort()).toEqual(['id', 'mail', 'nom', 'prenom']);
    });

    it('refuse un mail déjà pris par un autre compte, quelle que soit la casse (409)', async () => {
      const erreur = await echec(
        service.creerProf({
          nom: 'X',
          prenom: 'Y',
          mail: 'ALICE@ecole.fr',
          motDePasse: 'motdepasse',
        }),
      );

      expect(erreur.status).toBe(409);
    });

    it('refuse un mot de passe de plus de 72 octets, comme BCrypt côté back (400)', async () => {
      const erreur = await echec(
        service.creerProf({
          nom: 'X',
          prenom: 'Y',
          mail: 'x@ecole.fr',
          motDePasse: 'é'.repeat(40),
        }),
      );

      expect(erreur.status).toBe(400);
      expect(corpsErreur(erreur).detail).toBe('Le mot de passe est trop long.');
      expect(db.comptes.some((c) => c.mail === 'x@ecole.fr')).toBe(false);
    });

    it('refuse un mot de passe trop court avec le détail du champ (400)', async () => {
      const erreur = await echec(
        service.creerProf({ nom: 'X', prenom: 'Y', mail: 'x@ecole.fr', motDePasse: 'court' }),
      );

      expect(corpsErreur(erreur).champs).toHaveProperty('motDePasse');
    });

    it('garde le mot de passe quand on le laisse vide, et le nom suit sur ses cours', async () => {
      await firstValueFrom(
        service.modifierProf(1, {
          nom: 'Martin-Roux',
          prenom: 'Claire',
          mail: 'prof@ecole.fr',
          motDePasse: null,
        }),
      );

      expect(db.cours.find((c) => c.id === 1)?.prof.nom).toBe('Martin-Roux');
      expect(await seConnecterAvec('prof@ecole.fr', 'demo1234')).toBe(200);
    });

    it("ne modifie pas un compte qui n'est pas celui d'un formateur (404)", async () => {
      const erreur = await echec(
        service.modifierProf(2, {
          nom: 'X',
          prenom: 'Y',
          mail: 'alice@ecole.fr',
          motDePasse: null,
        }),
      );

      expect(erreur.status).toBe(404);
    });

    it('refuse de supprimer un formateur qui a des cours (409)', async () => {
      expect((await echec(service.supprimerProf(1))).status).toBe(409);
    });

    it('supprime un formateur sans cours', async () => {
      const prof = await firstValueFrom(
        service.creerProf({
          nom: 'Temp',
          prenom: 'T',
          mail: 'temp@ecole.fr',
          motDePasse: 'motdepasse',
        }),
      );

      await firstValueFrom(service.supprimerProf(prof.id));

      expect(await seConnecterAvec('temp@ecole.fr', 'motdepasse')).toBe(401);
    });
  });

  describe('élèves', () => {
    beforeEach(() => connecter('admin@ecole.fr'));

    it("filtre les élèves d'une promo, triés par nom", async () => {
      const eleves = await firstValueFrom(service.eleves(1));

      expect(eleves.map((e) => e.nom)).toEqual(['Durand', 'Moreau', 'Petit']);
    });

    it('crée un élève dans une promo, qui la voit en se connectant', async () => {
      const eleve = await firstValueFrom(
        service.creerEleve({
          nom: 'Roux',
          prenom: 'Zoé',
          mail: 'zoe@ecole.fr',
          motDePasse: 'motdepasse',
          promotionId: 2,
        }),
      );

      expect(eleve.promotion).toEqual({ id: 2, nom: 'B1 Cyber' });
      const reponse = await firstValueFrom(
        TestBed.inject(HttpClient).post<LoginResponse>('/api/auth/login', {
          mail: 'zoe@ecole.fr',
          motDePasse: 'motdepasse',
        }),
      );
      expect(reponse.compte.promotion?.id).toBe(2);
    });

    it('refuse une promo inconnue sans créer de compte (400)', async () => {
      const erreur = await echec(
        service.creerEleve({
          nom: 'R',
          prenom: 'Z',
          mail: 'z@ecole.fr',
          motDePasse: 'motdepasse',
          promotionId: 999,
        }),
      );

      expect(erreur.status).toBe(400);
      expect(db.comptes.some((c) => c.mail === 'z@ecole.fr')).toBe(false);
    });

    it('change un élève de promo', async () => {
      await firstValueFrom(
        service.modifierEleve(2, {
          nom: 'Durand',
          prenom: 'Alice',
          mail: 'alice@ecole.fr',
          motDePasse: null,
          promotionId: 2,
        }),
      );

      const b1 = await firstValueFrom(service.eleves(2));
      expect(b1.map((e) => e.prenom)).toContain('Alice');
    });

    it("refuse de supprimer un élève qui figure sur une feuille d'émargement (409)", async () => {
      connecter('prof@ecole.fr');
      await firstValueFrom(TestBed.inject(EmargementService).ouvrir(1));
      connecter('admin@ecole.fr');

      const erreur = await echec(service.supprimerEleve(2));

      expect(erreur.status).toBe(409);
      expect(corpsErreur(erreur).detail).toContain("feuille d'émargement");
    });

    it('supprime un élève sans historique', async () => {
      await firstValueFrom(service.supprimerEleve(6));

      expect(db.comptes.some((c) => c.id === 6)).toBe(false);
    });
  });

  describe('import CSV : requête envoyée par le service', () => {
    it('envoie le fichier et la promo en multipart vers /api/eleves/import', () => {
      TestBed.resetTestingModule();
      TestBed.configureTestingModule({
        providers: [provideHttpClient(), provideHttpClientTesting()],
      });
      const fichier = new File(['nom;prenom;mail'], 'promo.csv', { type: 'text/csv' });

      TestBed.inject(AdministrationService).importerEleves(7, fichier).subscribe();

      const requete = TestBed.inject(HttpTestingController).expectOne('/api/eleves/import');
      expect(requete.request.method).toBe('POST');
      const corps = requete.request.body as FormData;
      expect(corps).toBeInstanceOf(FormData);
      expect(corps.get('promotionId')).toBe('7');
      expect((corps.get('fichier') as File).name).toBe('promo.csv');
      requete.flush([]);
    });
  });

  /**
   * Le mock d'import reçoit un corps multipart écrit à la main : dans Vitest, fetch ne sait pas lire
   * un File ou un FormData de jsdom (« Vitest cannot read the bytes of a jsdom Blob »), alors qu'un
   * vrai navigateur, lui, le fait. Le service est testé à part ci-dessus.
   */
  describe('import CSV : règles du faux back-end', () => {
    beforeEach(() => connecter('admin@ecole.fr'));

    it('crée les élèves avec un mot de passe provisoire utilisable, même avec un BOM et des accents', async () => {
      const csv =
        '\uFEFFNom;Prénom;E-mail\r\nRoux;Zoé;zoe@ecole.fr\r\nBlanc;Hugo;hugo@ecole.fr\r\n';

      const reponse = await importerBrut(2, csv);

      expect(reponse.status).toBe(201);
      const importes = reponse.corps as EleveImporte[];
      expect(importes.map((e) => [e.nom, e.prenom, e.promotion.id])).toEqual([
        ['Roux', 'Zoé', 2],
        ['Blanc', 'Hugo', 2],
      ]);
      expect(importes[0].motDePasseProvisoire).toMatch(/^[a-km-zA-HJ-NP-Z2-9]{12}$/);
      expect(await seConnecterAvec('zoe@ecole.fr', importes[0].motDePasseProvisoire)).toBe(200);
    });

    it('lit un export Excel Windows (windows-1252) sans abîmer les accents', async () => {
      const octets = new Uint8Array([
        ...new TextEncoder().encode('nom;prenom;mail\nLeroy;Chlo'),
        0xe9, // « é » en windows-1252 : un octet seul, invalide en UTF-8
        ...new TextEncoder().encode(';c2@ecole.fr\n'),
      ]);

      const reponse = await importerBrut(1, octets);

      expect((reponse.corps as EleveImporte[])[0].prenom).toBe('Chloé');
    });

    it('refuse tout le fichier et liste chaque ligne à corriger', async () => {
      const csv = [
        'nom;prenom;mail',
        'Valide;Ligne;valide@ecole.fr',
        ';Sans nom;pas-un-mail',
        'Double;Un;double@ecole.fr',
        'Double;Deux;DOUBLE@ecole.fr',
        'Existant;Compte;alice@ecole.fr',
      ].join('\n');

      const reponse = await importerBrut(1, csv);

      expect(reponse.status).toBe(400);
      expect((reponse.corps as ProblemDetail).lignes).toEqual([
        { ligne: 3, message: "Le mail n'est pas valide, le nom est vide." },
        { ligne: 5, message: 'Le mail double@ecole.fr apparaît plusieurs fois dans le fichier.' },
        { ligne: 6, message: 'Le mail alice@ecole.fr est déjà utilisé par un autre compte.' },
      ]);
      expect(db.comptes.some((c) => c.mail === 'valide@ecole.fr')).toBe(false);
    });

    it('refuse un en-tête sans colonne mail', async () => {
      const reponse = await importerBrut(1, 'nom;prenom\nA;B');

      expect((reponse.corps as ProblemDetail).lignes?.[0].ligne).toBe(1);
    });

    it('refuse une promo inconnue', async () => {
      expect((await importerBrut(999, 'nom;prenom;mail\nA;B;ab@ecole.fr')).status).toBe(400);
    });

    it.each(['prof@ecole.fr', 'alice@ecole.fr'])("refuse l'import à %s (403)", async (mail) => {
      connecter(mail);

      expect((await importerBrut(1, 'nom;prenom;mail\nP;P;p@ecole.fr')).status).toBe(403);
      expect(db.comptes.some((c) => c.mail === 'p@ecole.fr')).toBe(false);
    });
  });

  describe('cours (ADR 0013)', () => {
    const demande = {
      nomCours: 'Gestion de projet',
      debut: '2099-01-15T09:00:00+01:00',
      fin: '2099-01-15T10:30:00+01:00',
      promotionId: 2,
      salleId: 2,
      profId: 5,
    };

    it('crée un cours pour le formateur choisi, en réponse la forme du contrat', async () => {
      connecter('admin@ecole.fr');

      const cours = await firstValueFrom(service.creerCours(demande));

      expect(cours).toMatchObject({
        nomCours: 'Gestion de projet',
        promotion: { id: 2, nom: 'B1 Cyber' },
        prof: { id: 5, nom: 'Nguyen', prenom: 'Thomas' },
        salle: { id: 2, numero: 101 },
        emargementOuvert: false,
        emargementOuvertLe: null,
      });
      expect(new Date(cours.debut).toISOString()).toBe('2099-01-15T08:00:00.000Z');
    });

    it.each(['prof@ecole.fr', 'alice@ecole.fr'])(
      'refuse la planification à %s (403)',
      async (mail) => {
        connecter(mail);

        expect((await echec(service.creerCours(demande))).status).toBe(403);
        expect((await echec(service.supprimerCours(1))).status).toBe(403);
      },
    );

    it("refuse un compte qui n'est pas celui d'un formateur (400)", async () => {
      connecter('admin@ecole.fr');

      const erreur = await echec(service.creerCours({ ...demande, profId: 2 })); // Alice, étudiante

      expect(erreur.status).toBe(400);
      expect(corpsErreur(erreur).detail).toBe('Formateur inconnu.');
    });

    it('refuse un créneau où le formateur a déjà cours, et accepte celui qui commence à la fin', async () => {
      connecter('admin@ecole.fr');
      await firstValueFrom(service.creerCours(demande));

      const erreur = await echec(
        service.creerCours({ ...demande, nomCours: 'Autre', promotionId: 1, salleId: 1 }),
      );
      expect(erreur.status).toBe(409);
      expect(corpsErreur(erreur).detail).toBe(
        'Thomas Nguyen a déjà un cours de 9 h 00 à 10 h 30 (Gestion de projet).',
      );

      const suivant = await firstValueFrom(
        service.creerCours({
          ...demande,
          debut: '2099-01-15T10:30:00+01:00',
          fin: '2099-01-15T12:00:00+01:00',
        }),
      );
      expect(suivant.id).toBeGreaterThan(0);
    });

    it('fige un cours dont la feuille a été ouverte (409 en modification et en suppression)', async () => {
      connecter('admin@ecole.fr');
      const cours = db.cours[0];
      cours.emargementOuvert = true;
      cours.emargementOuvertLe = new Date().toISOString();

      expect((await echec(service.modifierCours(cours.id, demande))).status).toBe(409);
      expect((await echec(service.supprimerCours(cours.id))).status).toBe(409);
    });

    it('refuse un instant sans fuseau (400)', async () => {
      connecter('admin@ecole.fr');

      const erreur = await echec(service.creerCours({ ...demande, debut: '2099-01-15T09:00:00' }));

      expect(erreur.status).toBe(400);
    });
  });
});

/** POST /api/eleves/import avec un corps multipart écrit octet par octet, et le jeton du compte connecté. */
async function importerBrut(
  promotionId: number,
  contenu: string | Uint8Array,
): Promise<{ status: number; corps: unknown }> {
  const limite = 'limite-de-test';
  const encodeur = new TextEncoder();
  const fichier = typeof contenu === 'string' ? encodeur.encode(contenu) : contenu;
  const corps = new Uint8Array([
    ...encodeur.encode(
      `--${limite}\r\nContent-Disposition: form-data; name="promotionId"\r\n\r\n${promotionId}\r\n` +
        `--${limite}\r\nContent-Disposition: form-data; name="fichier"; filename="eleves.csv"\r\n` +
        'Content-Type: text/csv\r\n\r\n',
    ),
    ...fichier,
    ...encodeur.encode(`\r\n--${limite}--\r\n`),
  ]);
  const reponse = await fetch('/api/eleves/import', {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${TestBed.inject(TokenStore).get()}`,
      'Content-Type': `multipart/form-data; boundary=${limite}`,
    },
    body: corps,
  });
  return { status: reponse.status, corps: await reponse.json() };
}
