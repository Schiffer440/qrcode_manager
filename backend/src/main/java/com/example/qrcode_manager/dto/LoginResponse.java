package com.example.qrcode_manager.dto;

/**
 * Réponse de POST /api/auth/login (contrat : {@code LoginResponse} dans models.ts).
 *
 * @param token jeton JWT à renvoyer dans l'en-tête {@code Authorization: Bearer <token>}
 */
public record LoginResponse(String token, CompteConnecteResponse compte) {}
