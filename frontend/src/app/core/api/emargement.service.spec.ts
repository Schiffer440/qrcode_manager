import {
  HttpErrorResponse,
  provideHttpClient,
  withFetch,
  withInterceptors,
} from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom, type Observable } from 'rxjs';
import { db } from '../../../mocks/data';
import { tokenPour } from '../../../mocks/handlers';
import { TRACE_VALIDE } from '../../../testing/feuille';
import { authInterceptor } from '../auth/auth.interceptor';
import { TokenStore } from '../auth/token-store';
import { EmargementService } from './emargement.service';
import { TAILLE_MAX_SIGNATURE, type LigneEmargement } from './models';

/** Cours 1 : « Architecture logicielle », Claire Martin, promo B3 Dev (Alice, Bob, Inès). */
const COURS = 1;

/** Status HTTP de l'erreur renvoyée par l'appel (échoue si l'appel réussit). */
async function statutErreur(appel: Observable<unknown>): Promise<number> {
  const erreur = await firstValueFrom(appel).then(
    () => null,
    (e: unknown) => e,
  );
  if (!(erreur instanceof HttpErrorResponse)) throw new Error("L'appel aurait dû échouer");
  return erreur.status;
}

describe('EmargementService : déroulé de la feuille (contre les mocks MSW)', () => {
  let service: EmargementService;

  /** Les appels suivants partent au nom de ce compte de démo. */
  function en(mail: string): void {
    TestBed.inject(TokenStore).set(tokenPour(db.comptes.find((c) => c.mail === mail)!));
  }

  function ligneDe(lignes: readonly LigneEmargement[], prenom: string): LigneEmargement {
    return lignes.find((l) => l.etudiant.prenom === prenom)!;
  }

  /** Ouvre la feuille et pointe les élèves donnés présents (en tant que Claire Martin). */
  async function ouvrirEtPointer(...prenoms: string[]): Promise<LigneEmargement[]> {
    en('prof@ecole.fr');
    await firstValueFrom(service.ouvrir(COURS));
    const lignes = await firstValueFrom(service.feuille(COURS));
    for (const prenom of prenoms) {
      await firstValueFrom(service.pointer(ligneDe(lignes, prenom).id, 'PRESENT'));
    }
    return firstValueFrom(service.feuille(COURS));
  }

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withFetch(), withInterceptors([authInterceptor]))],
    });
    service = TestBed.inject(EmargementService);
  });

  it('déroule tout : pointage, demande, signature, validation (les présents non signés passent absents)', async () => {
    const lignes = await ouvrirEtPointer('Alice', 'Bob');
    expect(lignes.map((l) => [l.etudiant.prenom, l.statut])).toEqual([
      ['Alice', 'PRESENT'],
      ['Inès', 'ABSENT'],
      ['Bob', 'PRESENT'],
    ]);

    const cours = await firstValueFrom(service.demanderSignatures(COURS));
    expect(cours.signatureDemandeeLe).not.toBeNull();

    en('alice@ecole.fr');
    expect((await firstValueFrom(service.demandesSignature())).map((d) => d.cours.id)).toEqual([
      COURS,
    ]);
    const signee = await firstValueFrom(service.signer(COURS, TRACE_VALIDE));
    expect(signee.signeLe).not.toBeNull();
    expect(await firstValueFrom(service.demandesSignature())).toEqual([]);

    en('prof@ecole.fr');
    const suivi = await firstValueFrom(service.feuille(COURS));
    expect(ligneDe(suivi, 'Alice').signature).toBe(TRACE_VALIDE);

    const validee = await firstValueFrom(service.valider(COURS));
    expect(validee.feuilleValideeLe).not.toBeNull();
    expect(validee.emargementOuvert).toBe(false);
    const finale = await firstValueFrom(service.feuille(COURS));
    expect(ligneDe(finale, 'Alice').statut).toBe('PRESENT');
    // Bob était noté présent mais n'a pas signé : il passe absent.
    expect(ligneDe(finale, 'Bob')).toMatchObject({ statut: 'ABSENT', scanneLe: null });
  });

  it("ne propose la signature qu'aux élèves notés présents", async () => {
    await ouvrirEtPointer('Alice');
    await firstValueFrom(service.demanderSignatures(COURS));

    en('bob@ecole.fr');
    expect(await firstValueFrom(service.demandesSignature())).toEqual([]);
    expect(await statutErreur(service.signer(COURS, TRACE_VALIDE))).toBe(403);
  });

  it('ne propose rien avant que le formateur ait demandé les signatures', async () => {
    await ouvrirEtPointer('Alice');

    en('alice@ecole.fr');
    expect(await firstValueFrom(service.demandesSignature())).toEqual([]);
    expect(await statutErreur(service.signer(COURS, TRACE_VALIDE))).toBe(409);
  });

  it("refuse d'envoyer la demande si aucun élève n'est noté présent", async () => {
    await ouvrirEtPointer();

    expect(await statutErreur(service.demanderSignatures(COURS))).toBe(409);
  });

  it('laisse signer un élève pointé après l’envoi de la demande', async () => {
    const lignes = await ouvrirEtPointer('Alice');
    await firstValueFrom(service.demanderSignatures(COURS));
    await firstValueFrom(service.pointer(ligneDe(lignes, 'Inès').id, 'PRESENT'));

    en('ines@ecole.fr');
    expect(await firstValueFrom(service.demandesSignature())).toHaveLength(1);
  });

  it('refuse une deuxième signature', async () => {
    await ouvrirEtPointer('Alice');
    await firstValueFrom(service.demanderSignatures(COURS));
    en('alice@ecole.fr');
    await firstValueFrom(service.signer(COURS, TRACE_VALIDE));

    expect(await statutErreur(service.signer(COURS, TRACE_VALIDE))).toBe(409);
  });

  it.each([
    ['vide', ''],
    ['un SVG complet (risque de script)', '<svg onload="alert(1)"><path d="M0 0"/></svg>'],
    ['des commandes non autorisées', 'M10 10 C20 20 30 30 40 40'],
    ['trop long', `M0 0${' L1 1'.repeat(TAILLE_MAX_SIGNATURE / 4)}`],
  ])('refuse un tracé %s (400)', async (_cas, trace) => {
    await ouvrirEtPointer('Alice');
    await firstValueFrom(service.demanderSignatures(COURS));

    en('alice@ecole.fr');
    expect(await statutErreur(service.signer(COURS, trace))).toBe(400);
  });

  it('refuse de repasser absent un élève qui a signé', async () => {
    const lignes = await ouvrirEtPointer('Alice');
    await firstValueFrom(service.demanderSignatures(COURS));
    en('alice@ecole.fr');
    await firstValueFrom(service.signer(COURS, TRACE_VALIDE));

    en('prof@ecole.fr');
    expect(await statutErreur(service.pointer(ligneDe(lignes, 'Alice').id, 'ABSENT'))).toBe(409);
  });

  it('fige la feuille validée : plus de pointage, de signature, ni de réouverture', async () => {
    const lignes = await ouvrirEtPointer('Alice');
    await firstValueFrom(service.demanderSignatures(COURS));
    await firstValueFrom(service.valider(COURS));

    expect(await statutErreur(service.pointer(ligneDe(lignes, 'Bob').id, 'PRESENT'))).toBe(409);
    expect(await statutErreur(service.ouvrir(COURS))).toBe(409);
    expect(await statutErreur(service.valider(COURS))).toBe(409);
    en('alice@ecole.fr');
    expect(await statutErreur(service.signer(COURS, TRACE_VALIDE))).toBe(409);
  });

  it("interdit à un autre formateur d'agir sur la feuille", async () => {
    await ouvrirEtPointer('Alice');

    en('prof2@ecole.fr');
    expect(await statutErreur(service.cours(COURS))).toBe(403);
    expect(await statutErreur(service.feuille(COURS))).toBe(403);
    expect(await statutErreur(service.demanderSignatures(COURS))).toBe(403);
    expect(await statutErreur(service.valider(COURS))).toBe(403);
  });

  it("interdit à un élève d'une autre promo de signer", async () => {
    await ouvrirEtPointer('Alice');
    await firstValueFrom(service.demanderSignatures(COURS));

    en('chloe@ecole.fr');
    expect(await statutErreur(service.signer(COURS, TRACE_VALIDE))).toBe(403);
  });

  it('interdit à un élève les routes du formateur', async () => {
    en('alice@ecole.fr');

    expect(await statutErreur(service.ouvrir(COURS))).toBe(403);
    expect(await statutErreur(service.feuille(COURS))).toBe(403);
  });
});
