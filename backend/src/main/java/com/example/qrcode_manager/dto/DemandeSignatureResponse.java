package com.example.qrcode_manager.dto;

import java.time.OffsetDateTime;

/** Signature attendue d'un élève noté présent, après la demande du formateur (contrat : {@code DemandeSignature}). */
public record DemandeSignatureResponse(CoursResumeResponse cours, OffsetDateTime demandeeLe) {}
