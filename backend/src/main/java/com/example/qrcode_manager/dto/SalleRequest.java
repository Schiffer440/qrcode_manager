package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Création ou modification d'une salle (contrat : {@code SalleRequest}). */
public record SalleRequest(@NotNull @Positive @Max(LimitesSaisie.NUMERO_SALLE_MAX) Integer numero) {}
