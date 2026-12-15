import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { http, HttpResponse } from 'msw';
import { firstValueFrom } from 'rxjs';
import { MOT_DE_PASSE_DEMO } from '../../../mocks/data';
import { server } from '../../../mocks/node';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';
import { TokenStore } from './token-store';

describe('AuthService (contre les mocks MSW)', () => {
  let auth: AuthService;
  let tokens: TokenStore;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withFetch(), withInterceptors([authInterceptor]))],
    });
    auth = TestBed.inject(AuthService);
    tokens = TestBed.inject(TokenStore);
  });

  it('connecte un utilisateur : jeton stocké et compte disponible', async () => {
    const compte = await firstValueFrom(
      auth.connecter({ mail: 'prof@ecole.fr', motDePasse: MOT_DE_PASSE_DEMO }),
    );

    expect(compte.role).toBe('PROF');
    expect(auth.compte()?.mail).toBe('prof@ecole.fr');
    expect(tokens.get()).not.toBeNull();
  });

  it('refuse un mauvais mot de passe sans rien stocker', async () => {
    const erreur = await firstValueFrom(
      auth.connecter({ mail: 'prof@ecole.fr', motDePasse: 'faux' }),
    ).catch((e) => e);

    expect(erreur.status).toBe(401);
    expect(auth.compte()).toBeNull();
    expect(tokens.get()).toBeNull();
  });

  it("ne restaure rien et n'appelle pas l'API sans jeton", async () => {
    // onUnhandledFrame: 'error' n'aiderait pas ici : /auth/me est mocké. On compte les appels.
    let appels = 0;
    server.use(
      http.get('/api/auth/me', () => {
        appels++;
        return HttpResponse.json({});
      }),
    );

    expect(await firstValueFrom(auth.restaurer())).toBe(false);
    expect(appels).toBe(0);
  });

  it('restaure la session à partir du jeton stocké', async () => {
    await firstValueFrom(auth.connecter({ mail: 'alice@ecole.fr', motDePasse: MOT_DE_PASSE_DEMO }));
    const jeton = tokens.get()!;
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withFetch(), withInterceptors([authInterceptor]))],
    });
    TestBed.inject(TokenStore).set(jeton);
    const authApresRechargement = TestBed.inject(AuthService);

    expect(await firstValueFrom(authApresRechargement.restaurer())).toBe(true);
    expect(authApresRechargement.compte()?.mail).toBe('alice@ecole.fr');
  });

  it('oublie un jeton refusé par le back (401)', async () => {
    tokens.set('jeton-expire');

    expect(await firstValueFrom(auth.restaurer())).toBe(false);
    expect(tokens.get()).toBeNull();
  });

  it('garde le jeton si le serveur est en panne (pas de déconnexion sur une 500)', async () => {
    tokens.set('jeton-valide');
    server.use(http.get('/api/auth/me', () => new HttpResponse(null, { status: 500 })));

    expect(await firstValueFrom(auth.restaurer())).toBe(false);
    expect(tokens.get()).toBe('jeton-valide');
  });

  it('se déconnecte : jeton et compte oubliés', async () => {
    await firstValueFrom(auth.connecter({ mail: 'prof@ecole.fr', motDePasse: MOT_DE_PASSE_DEMO }));

    auth.deconnecter();

    expect(auth.compte()).toBeNull();
    expect(tokens.get()).toBeNull();
  });
});
