import { HttpClient, provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { http, HttpResponse } from 'msw';
import { firstValueFrom } from 'rxjs';
import { server } from '../../../mocks/node';
import { authInterceptor } from './auth.interceptor';
import { TokenStore } from './token-store';

/**
 * Capture l'en-tête Authorization reçu « côté serveur » pour une URL donnée.
 * On passe par MSW plutôt que par un faux HttpHandler : la requête traverse
 * réellement HttpClient et sa chaîne d'intercepteurs.
 */
function capturerAuthorization(url: string): { valeur: () => string | null | undefined } {
  let recu: string | null | undefined;
  server.use(
    http.get(url, ({ request }) => {
      recu = request.headers.get('Authorization');
      return HttpResponse.json({});
    }),
  );
  return { valeur: () => recu };
}

describe('authInterceptor', () => {
  let client: HttpClient;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withFetch(), withInterceptors([authInterceptor]))],
    });
    client = TestBed.inject(HttpClient);
  });

  it('ajoute le jeton Bearer aux appels vers /api/...', async () => {
    TestBed.inject(TokenStore).set('jeton-123');
    const capture = capturerAuthorization('/api/test');

    await firstValueFrom(client.get('/api/test'));

    expect(capture.valeur()).toBe('Bearer jeton-123');
  });

  it("n'ajoute rien quand l'utilisateur n'est pas connecté", async () => {
    const capture = capturerAuthorization('/api/test');

    await firstValueFrom(client.get('/api/test'));

    expect(capture.valeur()).toBeNull();
  });

  it("n'envoie pas le jeton à une URL qui ressemble seulement à l'API (/apix)", async () => {
    TestBed.inject(TokenStore).set('jeton-123');
    const capture = capturerAuthorization('/apix/test');

    await firstValueFrom(client.get('/apix/test'));

    expect(capture.valeur()).toBeNull();
  });

  it("n'envoie jamais le jeton à un service tiers", async () => {
    TestBed.inject(TokenStore).set('jeton-123');
    const capture = capturerAuthorization('https://exemple.org/api/test');

    await firstValueFrom(client.get('https://exemple.org/api/test'));

    expect(capture.valeur()).toBeNull();
  });
});
