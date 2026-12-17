package com.example.qrcode_manager.dto;

/**
 * Personne citée dans une autre ressource (contrat : {@code Pick<Compte, 'id' | 'nom' | 'prenom'>}),
 * par exemple le formateur d'un cours. L'id est celui du compte.
 */
public record IdentiteResponse(Long id, String nom, String prenom) {}
