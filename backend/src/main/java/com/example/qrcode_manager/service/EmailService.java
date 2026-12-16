package com.example.qrcode_manager.service;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private final BrevoService brevoService;

    @Value("${brevo.templates.welcome}")
    private long welcomeTemplate;

    @Value("${brevo.templates.password-reset}")
    private long passwordResetTemplate;

    @Value("${brevo.templates.emargement}")
    private long emargementTemplate;

    public EmailService(BrevoService brevoService) {
        this.brevoService = brevoService;
    }

    // Création de compte
    public String sendWelcomeEmail(
            String email,
            String firstname
    ) {
        return brevoService.sendTemplate(
                email,
                welcomeTemplate,
                Map.of("FIRSTNAME", firstname)
        );
    }

    // Réinitialisation du mot de passe
    public String sendPasswordResetEmail(
            String email,
            String firstname
    ) {
        return brevoService.sendTemplate(
                email,
                passwordResetTemplate,
                Map.of(
                        "FIRSTNAME", firstname
                )
        );
    }

    // Envoi d'émargement
    public String sendEmargementEmail(
            String email,
            String firstname,
            String emargementLink
    ) {
        return brevoService.sendTemplate(
                email,
                emargementTemplate,
                Map.of(
                        "FIRSTNAME", firstname,
                        "EMARGEMENT_LINK", emargementLink
                )
        );
    }
}
