package com.example.qrcode_manager.dto;

/**
 * Élève (contrat : {@code Eleve}). L'id est celui de son compte, comme {@code LigneEmargement.etudiant.id}.
 * Jamais de mot de passe.
 */
public record EleveResponse(Long id, String nom, String prenom, String mail, PromotionResponse promotion) {}
