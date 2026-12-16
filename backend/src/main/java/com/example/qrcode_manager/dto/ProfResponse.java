package com.example.qrcode_manager.dto;

/**
 * Formateur (contrat : {@code Prof}). L'id est celui de son compte, comme {@code Cours.prof.id}.
 * Jamais de mot de passe.
 */
public record ProfResponse(Long id, String nom, String prenom, String mail) {}
