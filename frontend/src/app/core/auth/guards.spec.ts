import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree } from '@angular/router';
import { firstValueFrom, isObservable, Observable } from 'rxjs';
import { configurerApplication, connecterEnTantQue, ouvrir } from '../../../testing/navigation';
import { connecteGuard, urlDeRetourSure } from './guards';

describe('urlDeRetourSure', () => {
  it.each(['/', '/cours/4', '/cours/4?onglet=presences'])('accepte le chemin interne %s', (url) => {
    expect(urlDeRetourSure(url)).toBe(url);
  });

  it.each([
    ['absente', null],
    ['vide', ''],
    ['protocole-relative', '//pirate.example/connexion'],
    ['absolue', 'https://pirate.example'],
    ['avec antislash', '/\\pirate.example'],
    ['javascript:', 'javascript:alert(1)'],
  ])("refuse une URL %s et renvoie vers l'accueil", (_cas, url) => {
    expect(urlDeRetourSure(url)).toBe('/');
  });
});

describe('Accès aux pages selon la connexion', () => {
  beforeEach(() => {
    localStorage.clear();
    configurerApplication();
  });

  it("renvoie un visiteur non connecté vers la connexion dès l'arrivée sur le site", async () => {
    await ouvrir('/');

    expect(TestBed.inject(Router).url).toBe('/connexion');
  });

  it('renvoie aussi vers la connexion depuis une adresse inconnue', async () => {
    await ouvrir('/nimporte-quoi');

    expect(TestBed.inject(Router).url).toBe('/connexion');
  });

  it('mémorise la page demandée pour y revenir après connexion', async () => {
    const etat = { url: '/cours/4' } as RouterStateSnapshot;
    const resultat = TestBed.runInInjectionContext(() =>
      connecteGuard({} as ActivatedRouteSnapshot, etat),
    );
    const arbre = await firstValueFrom(resultat as Observable<boolean | UrlTree>);

    expect(isObservable(resultat)).toBe(true);
    expect(arbre.toString()).toBe('/connexion?retour=%2Fcours%2F4');
  });

  it("renvoie un utilisateur déjà connecté de la connexion vers l'accueil", async () => {
    connecterEnTantQue('alice@ecole.fr');

    await ouvrir('/connexion');

    expect(TestBed.inject(Router).url).toBe('/');
  });

  it('oublie un jeton invalide et affiche la connexion', async () => {
    localStorage.setItem('emargement.token', 'jeton-falsifie');

    await ouvrir('/');

    expect(TestBed.inject(Router).url).toBe('/connexion');
    expect(localStorage.getItem('emargement.token')).toBeNull();
  });
});
