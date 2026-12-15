package com.example.qrcode_manager.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CompteCreateRequest(
    /** Seulement les trois rôles connus, sans tenir compte de la casse (enregistré en majuscules). */
    @NotBlank @Pattern(regexp = "(?i)ETUDIANT|PROF|ADMIN", message = "Rôle attendu : ETUDIANT, PROF ou ADMIN")
    String role,
    @NotBlank String nom,
    @NotBlank String prenom,
    @NotBlank @Email String mail,
    @NotBlank @Size(min = 8, max = 100) String motDePasse
) {}
