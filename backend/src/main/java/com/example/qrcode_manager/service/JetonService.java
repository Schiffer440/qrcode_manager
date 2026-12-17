package com.example.qrcode_manager.service;

import com.example.qrcode_manager.config.JwtProperties;
import com.example.qrcode_manager.config.SecurityConfig;
import com.example.qrcode_manager.entity.Compte;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/**
 * Émet les jetons d'authentification (JWT signé HS256, ADR 0011).
 *
 * <p>Le jeton ne contient que l'id du compte ({@code sub}), son rôle et ses dates : il est lisible
 * par quiconque le détient, jamais d'information sensible dedans.
 */
@Service
public class JetonService {

    private final JwtEncoder encodeur;
    private final JwtProperties proprietes;
    private final Clock clock;

    public JetonService(JwtEncoder encodeur, JwtProperties proprietes, Clock clock) {
        this.encodeur = encodeur;
        this.proprietes = proprietes;
        this.clock = clock;
    }

    public String emettre(Compte compte) {
        Instant maintenant = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .subject(String.valueOf(compte.getId()))
            // Pour information seulement : les droits sont recalculés depuis la base à chaque requête
            // (ConvertisseurJetonCompte), un rôle retiré prend donc effet tout de suite.
            .claim(SecurityConfig.CLAIM_ROLE, compte.getRole().trim().toUpperCase(Locale.ROOT))
            .issuedAt(maintenant)
            .expiresAt(maintenant.plus(proprietes.duree()))
            .build();
        JwsHeader entete = JwsHeader.with(MacAlgorithm.HS256).build();
        return encodeur.encode(JwtEncoderParameters.from(entete, claims)).getTokenValue();
    }
}
