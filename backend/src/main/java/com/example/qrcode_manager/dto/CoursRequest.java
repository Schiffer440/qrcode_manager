package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Création ou modification d'un cours par son formateur. Pas de profId : le formateur est toujours
 * celui du jeton (ADR 0011), comme CreerCoursRequest dans le contrat.
 */
public record CoursRequest(
    /** Nom du cours (contrat : CreerCoursRequest.nomCours). */
    @NotBlank @Size(max = LimitesSaisie.TAILLE_MAX_NOM_COURS) String nomCours,
    @NotNull LocalTime heureDebut,
    @NotNull LocalTime heureFin,
    @NotNull @Positive Long promotionId,
    @NotNull LocalDate jour,
    @NotNull @Positive Long salleId
) {}
