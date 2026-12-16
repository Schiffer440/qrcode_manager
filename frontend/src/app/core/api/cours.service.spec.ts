import {
  HttpErrorResponse,
  provideHttpClient,
  withFetch,
  withInterceptors,
} from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { http, HttpResponse } from 'msw';
import { firstValueFrom } from 'rxjs';
import { db } from '../../../mocks/data';
import { tokenPour } from '../../../mocks/handlers';
import { server } from '../../../mocks/node';
import { authInterceptor } from '../auth/auth.interceptor';
import { TokenStore } from '../auth/token-store';
import { jourParis } from '../dates/paris';
import { CoursService } from './cours.service';

/** Jour à Paris au format YYYY-MM-DD, comme le calcule le back. */
const aujourdhui = (): string => jourParis();

function connecter(mail: string): void {
  const compte = db.comptes.find((c) => c.mail === mail)!;
  TestBed.inject(TokenStore).set(tokenPour(compte));
}

describe('CoursService (contre les mocks MSW)', () => {
  let service: CoursService;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withFetch(), withInterceptors([authInterceptor]))],
    });
    service = TestBed.inject(CoursService);
  });

  it('renvoie les cours du jour du prof connecté, triés par heure', async () => {
    connecter('prof@ecole.fr');

    const cours = await firstValueFrom(service.duJour(aujourdhui()));

    expect(cours.map((c) => c.nomCours)).toEqual(['Architecture logicielle', 'Tests automatisés']);
  });

  it('ne renvoie rien pour un autre jour', async () => {
    connecter('alice@ecole.fr');

    const cours = await firstValueFrom(service.duJour('2000-01-01'));

    expect(cours).toEqual([]);
  });

  it('échoue en 401 sans être connecté', async () => {
    const erreur = await firstValueFrom(service.duJour(aujourdhui())).catch((e) => e);

    expect(erreur).toBeInstanceOf(HttpErrorResponse);
    expect((erreur as HttpErrorResponse).status).toBe(401);
  });

  it("refuse la création d'un cours à un étudiant (403)", async () => {
    connecter('alice@ecole.fr');

    const erreur = await firstValueFrom(
      service.creer({
        nomCours: 'Cours pirate',
        debut: '2026-12-15T09:00:00Z',
        fin: '2026-12-15T10:00:00Z',
        promotionId: 1,
        salleId: 1,
      }),
    ).catch((e) => e);

    expect((erreur as HttpErrorResponse).status).toBe(403);
  });

  it('remonte une panne serveur (handler surchargé pour ce test seulement)', async () => {
    connecter('prof@ecole.fr');
    server.use(http.get('/api/cours', () => new HttpResponse(null, { status: 500 })));

    const erreur = await firstValueFrom(service.duJour(aujourdhui())).catch((e) => e);

    expect((erreur as HttpErrorResponse).status).toBe(500);
  });

  it.each([
    ['des dates illisibles', { debut: 'pas une date', fin: 'pas une date' }],
    ['un nom de cours trop long', { nomCours: 'x'.repeat(201) }],
  ])('refuse la création avec %s (400)', async (_cas, champs) => {
    connecter('prof@ecole.fr');
    const maintenant = new Date();

    const erreur = await firstValueFrom(
      service.creer({
        nomCours: 'Cours',
        debut: maintenant.toISOString(),
        fin: new Date(maintenant.getTime() + 60_000).toISOString(),
        promotionId: 1,
        salleId: 1,
        ...champs,
      }),
    ).catch((e) => e);

    expect((erreur as HttpErrorResponse).status).toBe(400);
  });
});
