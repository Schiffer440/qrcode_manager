package com.example.qrcode_manager.dto;

import java.time.OffsetDateTime;

public record EmargementResponse(
    Long id,
    Long coursId,
    OffsetDateTime dateCreation,
    Boolean valide,
    long nombreEleves,
    long nombreSignes
) {}
