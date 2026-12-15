import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FORMAT_TRACE_SIGNATURE } from '../../core/api/models';
import { ZoneSignature } from './zone-signature';

@Component({
  imports: [ZoneSignature],
  template: `<app-zone-signature [(trace)]="trace" />`,
})
class Hote {
  readonly trace = signal('');
}

/** Événement de pointeur (jsdom n'a pas toujours PointerEvent : MouseEvent porte les mêmes coordonnées). */
function pointeur(cible: Element, type: string, x: number, y: number): void {
  cible.dispatchEvent(new MouseEvent(type, { clientX: x, clientY: y, bubbles: true }));
}

describe('ZoneSignature', () => {
  async function creer() {
    const fixture = TestBed.createComponent(Hote);
    await fixture.whenStable();
    const surface = (fixture.nativeElement as HTMLElement).querySelector('svg')!;
    return { fixture, surface, hote: fixture.componentInstance };
  }

  it('transforme un tracé en attribut d de chemin SVG accepté par le back', async () => {
    const { fixture, surface, hote } = await creer();

    pointeur(surface, 'pointerdown', 10, 20);
    pointeur(surface, 'pointermove', 40, 60);
    pointeur(surface, 'pointermove', 41, 60); // trop proche du point précédent : ignoré
    pointeur(surface, 'pointermove', 90, 30);
    pointeur(surface, 'pointerup', 90, 30);
    await fixture.whenStable();

    expect(hote.trace()).toBe('M10 20 L40 60 L90 30');
    expect(FORMAT_TRACE_SIGNATURE.test(hote.trace())).toBe(true);
    expect(surface.getAttribute('aria-label')).toBe('Zone de signature, signature tracée');
  });

  it("n'enregistre rien tant que le doigt n'est pas posé", async () => {
    const { surface, hote } = await creer();

    pointeur(surface, 'pointermove', 40, 60);

    expect(hote.trace()).toBe('');
  });

  it('borne le tracé au cadre de 600 × 200', async () => {
    const { surface, hote } = await creer();

    pointeur(surface, 'pointerdown', -50, 900);

    expect(hote.trace()).toBe('M0 200');
  });

  it('efface la signature', async () => {
    const { fixture, surface, hote } = await creer();
    pointeur(surface, 'pointerdown', 10, 20);
    await fixture.whenStable();

    [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')]
      .find((b) => b.textContent?.trim() === 'Effacer')!
      .click();
    await fixture.whenStable();

    expect(hote.trace()).toBe('');
    expect(surface.getAttribute('aria-label')).toBe('Zone de signature, vide');
  });
});
