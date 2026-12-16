package com.example.qrcode_manager.dto;

/**
 * Promo vue dans les listes (contrat : {@code PromotionDetaillee}).
 *
 * @param salle salle attitrée, ou null si aucune
 * @param nombreEleves élèves actuellement inscrits dans la promo
 */
public record PromotionDetailResponse(Long id, String nom, SalleResponse salle, long nombreEleves) {}
