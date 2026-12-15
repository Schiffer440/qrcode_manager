package com.example.qrcode_manager.dto;

/**
 * Compte connecté, renvoyé par /api/auth/login et /api/auth/me (contrat : {@code Compte} dans models.ts).
 * Ne contient jamais le mot de passe.
 *
 * @param promotion renseignée uniquement pour un étudiant, sinon null
 */
public record CompteConnecteResponse(
    Long id,
    String role,
    String nom,
    String prenom,
    String mail,
    PromotionResponse promotion
) {}
