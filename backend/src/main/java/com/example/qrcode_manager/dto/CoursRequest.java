package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.time.LocalTime;

public record CoursRequest(
    @NotNull LocalTime heureDebut,
    @NotNull LocalTime heureFin,
    @NotNull @Positive Long promotionId,
    @NotNull @Positive Long profId,
    @NotNull LocalDate jour,
    @NotNull @Positive Long salleId
) {}
