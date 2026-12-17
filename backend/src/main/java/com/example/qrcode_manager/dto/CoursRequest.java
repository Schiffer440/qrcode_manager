package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

/**
 * Création ou modification d'un cours par l'administration (contrat : {@code CreerCoursRequest}, ADR 0013).
 *
 * @param debut début, en ISO 8601 avec fuseau ; ramené à l'heure de Paris, secondes ignorées
 * @param fin fin, le même jour que le début à l'heure de Paris
 * @param profId id du <strong>compte</strong> du formateur, comme partout dans l'administration (ADR 0012)
 */
public record CoursRequest(
    @NotBlank @Size(max = LimitesSaisie.TAILLE_MAX_NOM_COURS) String nomCours,
    @NotNull OffsetDateTime debut,
    @NotNull OffsetDateTime fin,
    @NotNull @Positive Long promotionId,
    @NotNull @Positive Long salleId,
    @NotNull @Positive Long profId
) {}
