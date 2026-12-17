package com.example.qrcode_manager.dto;

import java.time.OffsetDateTime;

/** Cours cité dans une autre ressource (contrat : {@code Pick<Cours, 'id' | 'nomCours' | 'debut' | 'fin'>}). */
public record CoursResumeResponse(Long id, String nomCours, OffsetDateTime debut, OffsetDateTime fin) {}
