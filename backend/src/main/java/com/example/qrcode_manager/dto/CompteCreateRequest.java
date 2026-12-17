package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CompteCreateRequest(
    /**
     * Seulement ADMIN (casse ignorée) : un formateur ou un élève se crée par /api/profs ou /api/eleves,
     * qui créent aussi sa fiche. Sinon on obtiendrait un compte sans fiche, absent des listes (ADR 0012).
     */
    @NotBlank @Pattern(regexp = "(?i)ADMIN", message = "Cette route ne crée que des comptes ADMIN : utilisez /api/profs ou /api/eleves")
    String role,
    @NotBlank String nom,
    @NotBlank String prenom,
    @NotBlank @Email String mail,
    @NotBlank @Size(min = 8, max = 100) String motDePasse
) {}
