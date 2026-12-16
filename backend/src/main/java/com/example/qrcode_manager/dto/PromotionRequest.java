package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Création ou modification d'une promo (contrat : {@code PromotionRequest}).
 *
 * @param salleId salle attitrée, ou null pour aucune
 */
public record PromotionRequest(
    @NotBlank @Size(max = LimitesSaisie.TAILLE_MAX_NOM_PROMOTION) String nom,
    @Positive Long salleId
) {}
