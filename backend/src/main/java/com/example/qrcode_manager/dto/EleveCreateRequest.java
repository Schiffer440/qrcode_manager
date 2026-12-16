package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Création d'un élève : son compte et sa fiche dans une promo, en une seule fois (contrat : {@code CreerEleveRequest}). */
public record EleveCreateRequest(
    @NotBlank @Size(max = LimitesSaisie.TAILLE_MAX_NOM) String nom,
    @NotBlank @Size(max = LimitesSaisie.TAILLE_MAX_NOM) String prenom,
    @NotBlank @Email @Size(max = LimitesSaisie.TAILLE_MAX_MAIL) String mail,
    @NotBlank @Size(min = LimitesSaisie.TAILLE_MIN_MOT_DE_PASSE, max = LimitesSaisie.TAILLE_MAX_MOT_DE_PASSE) String motDePasse,
    @NotNull @Positive Long promotionId
) {}
