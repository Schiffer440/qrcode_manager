package com.example.qrcode_manager.dto;

import java.time.OffsetDateTime;

/** Historique d'un élève : une ligne par feuille où il figure (contrat : {@code EmargementEtudiant}). */
public record EmargementEtudiantResponse(Long id, CoursResumeResponse cours, String statut, OffsetDateTime signeLe) {}
