package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Modification d'un élève, dont son changement de promo (contrat : {@code ModifierEleveRequest}).
 * Les feuilles d'émargement déjà ouvertes ne changent pas (ADR 0007).
 *
 * @param motDePasse nouveau mot de passe provisoire, ou null pour garder l'actuel
 */
public record EleveUpdateRequest(
    @NotBlank @Size(max = LimitesSaisie.TAILLE_MAX_NOM) String nom,
    @NotBlank @Size(max = LimitesSaisie.TAILLE_MAX_NOM) String prenom,
    @NotBlank @Email @Size(max = LimitesSaisie.TAILLE_MAX_MAIL) String mail,
    @Size(min = LimitesSaisie.TAILLE_MIN_MOT_DE_PASSE, max = LimitesSaisie.TAILLE_MAX_MOT_DE_PASSE) String motDePasse,
    @NotNull @Positive Long promotionId
) {}
