package com.example.qrcode_manager.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Horloge de l'application. Toute règle qui dépend de l'heure (expiration des jetons, limite de
 * tentatives de connexion…) la reçoit par injection, pour pouvoir être testée avec une autre heure.
 */
@Configuration
public class HorlogeConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
