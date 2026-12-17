package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Modification d'un formateur (contrat : {@code ModifierProfRequest}).
 *
 * @param motDePasse nouveau mot de passe provisoire, ou null pour garder l'actuel
 */
public record ProfUpdateRequest(
    @NotBlank @Size(max = LimitesSaisie.TAILLE_MAX_NOM) String nom,
    @NotBlank @Size(max = LimitesSaisie.TAILLE_MAX_NOM) String prenom,
    @NotBlank @Email @Size(max = LimitesSaisie.TAILLE_MAX_MAIL) String mail,
    @Size(min = LimitesSaisie.TAILLE_MIN_MOT_DE_PASSE, max = LimitesSaisie.TAILLE_MAX_MOT_DE_PASSE) String motDePasse
) {}
