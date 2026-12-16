/** « 1 élève », « 2 élèves », « 0 élève » : accord en nombre des messages (0 et 1 au singulier, règle française). */
export function pluriel(nombre: number, singulier: string, plurielForme = `${singulier}s`): string {
  return `${nombre} ${nombre > 1 ? plurielForme : singulier}`;
}
