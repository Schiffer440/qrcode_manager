package com.example.qrcode_manager.dto;

import java.time.LocalDate;
import java.time.LocalTime;

public record CoursResponse(
    Long id,
    String nomCours,
    LocalTime heureDebut,
    LocalTime heureFin,
    LocalDate jour,
    Long promotionId,
    String promotionNom,
    Long profId,
    String nomProf,
    String prenomProf,
    Long salleId,
    Integer numeroSalle
) {}
