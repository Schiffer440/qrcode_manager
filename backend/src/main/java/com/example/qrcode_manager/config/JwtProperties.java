package com.example.qrcode_manager.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Réglages des jetons d'authentification (préfixe {@code app.jwt}, voir application.properties).
 *
 * @param secret secret HMAC partagé, lu dans la variable d'environnement JWT_SECRET (au moins 32 octets)
 * @param duree  durée de vie d'un jeton (8 h par défaut : une journée de cours)
 */
@ConfigurationProperties("app.jwt")
public record JwtProperties(String secret, Duration duree) {}
