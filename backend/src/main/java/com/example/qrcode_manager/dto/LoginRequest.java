package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Corps de POST /api/auth/login (contrat : {@code LoginRequest} dans models.ts).
 * Le mot de passe arrive en clair, protégé par HTTPS : c'est le back qui le compare au haché BCrypt.
 */
public record LoginRequest(
    @NotBlank @Size(max = 255) String mail,
    @NotBlank @Size(max = 100) String motDePasse
) {}
