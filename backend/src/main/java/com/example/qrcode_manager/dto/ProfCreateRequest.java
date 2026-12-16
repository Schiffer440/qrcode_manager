package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Création d'un formateur : son compte et sa fiche, en une seule fois (contrat : {@code CreerProfRequest}).
 * Le mot de passe provisoire est choisi par l'administration, qui le transmet au formateur.
 */
public record ProfCreateRequest(
    @NotBlank @Size(max = LimitesSaisie.TAILLE_MAX_NOM) String nom,
    @NotBlank @Size(max = LimitesSaisie.TAILLE_MAX_NOM) String prenom,
    @NotBlank @Email @Size(max = LimitesSaisie.TAILLE_MAX_MAIL) String mail,
    @NotBlank @Size(min = LimitesSaisie.TAILLE_MIN_MOT_DE_PASSE, max = LimitesSaisie.TAILLE_MAX_MOT_DE_PASSE) String motDePasse
) {}
