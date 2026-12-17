package com.example.qrcode_manager.dto;

public record CompteUpdateRequest(
        String nom,
        String prenom,
        String mail,
        String motDePasse
) {}