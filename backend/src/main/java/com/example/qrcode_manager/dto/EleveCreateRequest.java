package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record EleveCreateRequest(
    @NotNull @Positive Long compteId,
    @NotNull @Positive Long promotionId
) {}
