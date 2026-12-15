package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CompteCreateRequest(
    @NotBlank String role,
    @NotBlank String nom,
    @NotBlank String prenom,
    @NotBlank @Email String mail,
    @NotBlank @Size(min = 8, max = 100) String motDePasse
) {}
