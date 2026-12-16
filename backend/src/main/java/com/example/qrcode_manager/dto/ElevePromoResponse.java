package com.example.qrcode_manager.dto;

/**
 * Élève d'une promo, vu par un formateur (contrat : {@code ElevePromo}) : nom et prénom seulement,
 * le formateur n'a pas besoin du mail. L'id est celui du compte.
 */
public record ElevePromoResponse(Long id, String nom, String prenom) {}
