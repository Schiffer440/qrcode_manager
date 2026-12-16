import { FormControl, Validators, type ValidatorFn } from '@angular/forms';
import { LIMITES_SAISIE } from '../../core/api/models';

/**
 * Champs communs aux formulaires de formateur et d'élève : nom, prénom, mail, mot de passe provisoire.
 * Mêmes limites que le back (LIMITES_SAISIE) : le front prévient, le back décide.
 */
export function champsPersonne() {
  const texte = (max: number) =>
    new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(max)],
    });
  return {
    nom: texte(LIMITES_SAISIE.tailleMaxNom),
    prenom: texte(LIMITES_SAISIE.tailleMaxNom),
    mail: new FormControl('', {
      nonNullable: true,
      validators: [
        Validators.required,
        Validators.email,
        Validators.maxLength(LIMITES_SAISIE.tailleMaxMail),
      ],
    }),
    motDePasse: new FormControl('', { nonNullable: true }),
  };
}

/**
 * Mot de passe obligatoire à la création ; à la modification, un champ vide garde l'actuel.
 * Rien ne vérifie la longueur d'un champ vide (minlength l'accepte) : seul `required` l'impose.
 */
export function exigerMotDePasse(controle: FormControl<string>, obligatoire: boolean): void {
  controle.setValidators([
    ...(obligatoire ? [Validators.required] : []),
    Validators.minLength(LIMITES_SAISIE.tailleMinMotDePasse),
    Validators.maxLength(LIMITES_SAISIE.tailleMaxMotDePasse),
    octetsMax,
  ]);
  controle.updateValueAndValidity();
}

/** BCrypt n'utilise que 72 octets : « é » en compte deux. Même règle que le back, prévenue avant l'envoi. */
const octetsMax: ValidatorFn = (controle) =>
  new TextEncoder().encode(controle.value ?? '').length > LIMITES_SAISIE.tailleMaxMotDePasseOctets
    ? { octets: true }
    : null;

export const MESSAGES_PERSONNE = {
  nom: {
    required: 'Saisissez le nom.',
    pattern: 'Saisissez le nom.',
    maxlength: `${LIMITES_SAISIE.tailleMaxNom} caractères au plus.`,
  },
  prenom: {
    required: 'Saisissez le prénom.',
    pattern: 'Saisissez le prénom.',
    maxlength: `${LIMITES_SAISIE.tailleMaxNom} caractères au plus.`,
  },
  mail: {
    required: "Saisissez l'adresse mail.",
    email: "Cette adresse mail n'est pas valide.",
    maxlength: `${LIMITES_SAISIE.tailleMaxMail} caractères au plus.`,
  },
  motDePasse: {
    required: 'Choisissez un mot de passe provisoire, ou cliquez sur « Générer ».',
    minlength: `${LIMITES_SAISIE.tailleMinMotDePasse} caractères au moins.`,
    maxlength: `${LIMITES_SAISIE.tailleMaxMotDePasse} caractères au plus.`,
    octets: 'Mot de passe trop long : les lettres accentuées comptent double.',
  },
} as const;

/** Sans caractères qu'on confond à la lecture (0/O, 1/l/I) : le mot de passe est dicté ou recopié. */
const ALPHABET = 'abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789';

/** Mot de passe provisoire de 12 caractères, tiré par le générateur cryptographique du navigateur. */
export function genererMotDePasse(longueur = 12): string {
  // Rejet des valeurs au-delà du plus grand multiple de la taille de l'alphabet : pas de biais de modulo.
  const limite = Math.floor(0x1_0000_0000 / ALPHABET.length) * ALPHABET.length;
  let resultat = '';
  while (resultat.length < longueur) {
    for (const n of crypto.getRandomValues(new Uint32Array(longueur))) {
      if (n < limite && resultat.length < longueur) resultat += ALPHABET[n % ALPHABET.length];
    }
  }
  return resultat;
}
