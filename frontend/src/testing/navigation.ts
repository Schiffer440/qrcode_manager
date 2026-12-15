import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../app/app.routes';
import { authInterceptor } from '../app/core/auth/auth.interceptor';
import { TokenStore } from '../app/core/auth/token-store';
import { db } from '../mocks/data';
import { tokenPour } from '../mocks/handlers';

/**
 * Outils de test des pages : vraie configuration de routes et d'HTTP de l'application,
 * avec les mocks MSW comme back. Les guards, l'intercepteur et les pages s'exécutent réellement.
 */
export function configurerApplication(providers: unknown[] = []): void {
  TestBed.configureTestingModule({
    providers: [
      provideRouter(routes),
      provideHttpClient(withFetch(), withInterceptors([authInterceptor])),
      ...(providers as never[]),
    ],
  });
}

/** Simule une session existante (jeton stocké) pour le compte de démo donné. */
export function connecterEnTantQue(mail: string): void {
  const compte = db.comptes.find((c) => c.mail === mail);
  if (!compte) throw new Error(`Compte de démo inconnu : ${mail}`);
  TestBed.inject(TokenStore).set(tokenPour(compte));
}

/** Navigue vers l'URL et attend la fin des guards, du chargement des pages et des requêtes HTTP. */
export async function ouvrir(
  url: string,
): Promise<{ harness: RouterTestingHarness; page: HTMLElement }> {
  const harness = await RouterTestingHarness.create();
  await harness.navigateByUrl(url);
  await harness.fixture.whenStable();
  return { harness, page: harness.routeNativeElement as HTMLElement };
}

/** Saisit une valeur dans un champ comme le ferait l'utilisateur. */
export function saisir(page: HTMLElement, selecteur: string, valeur: string): void {
  const champ = page.querySelector<HTMLInputElement>(selecteur);
  if (!champ) throw new Error(`Champ introuvable : ${selecteur}`);
  champ.value = valeur;
  champ.dispatchEvent(new Event('input'));
}

/** Clique sur le bouton dont le texte visible correspond exactement. */
export function cliquerSur(page: HTMLElement, texte: string): void {
  const bouton = [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === texte);
  if (!bouton) throw new Error(`Bouton introuvable : ${texte}`);
  bouton.click();
}
