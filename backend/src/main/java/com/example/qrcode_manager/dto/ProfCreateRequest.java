package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ProfCreateRequest(@NotNull @Positive Long compteId) {}
