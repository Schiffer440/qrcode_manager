package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.NotBlank;

public record PromotionRequest(@NotBlank String nom) {}
