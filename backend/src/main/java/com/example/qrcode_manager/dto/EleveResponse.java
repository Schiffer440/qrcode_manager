package com.example.qrcode_manager.dto;

public record EleveResponse(
    Long id, Long compteId, String nom, String prenom, String mail,
    Long promotionId, String promotionNom
) {}
