package com.example.qrcode_manager.dto;

import java.time.OffsetDateTime;

public record EmargementEleveResponse(
    Long id,
    Long eleveId,
    String nom,
    String prenom,
    String mail,
    OffsetDateTime heure,
    Boolean signe
) {}
