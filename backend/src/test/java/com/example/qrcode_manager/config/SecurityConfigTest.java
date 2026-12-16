package com.example.qrcode_manager.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.qrcode_manager.testing.HorlogeReglable;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

/** Règles de démarrage et de validation des jetons, sans contexte Spring. */
class SecurityConfigTest {

    private final SecurityConfig config = new SecurityConfig();

    private static JwtProperties secret(String valeur) {
        return new JwtProperties(valeur, Duration.ofHours(8));
    }

    @Test
    void refuseDeDemarrerSansSecret() {
        assertThatThrownBy(() -> config.cleJwt(secret(""))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> config.cleJwt(secret(null))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refuseDeDemarrerAvecUnSecretTropCourt() {
        assertThatThrownBy(() -> config.cleJwt(secret("x".repeat(SecurityConfig.TAILLE_MIN_SECRET - 1))))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refuseDeDemarrerAvecUnSecretPublie() {
        for (String publie : SecurityConfig.SECRETS_PUBLICS) {
            assertThatThrownBy(() -> config.cleJwt(secret(publie))).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void accepteUnSecretAleatoireAssezLong() {
        assertThat(config.cleJwt(secret("x".repeat(SecurityConfig.TAILLE_MIN_SECRET)))).isNotNull();
    }

    private static Jwt jetonExpirantA(Instant expiration) {
        Map<String, Object> claims = expiration == null ? Map.of("sub", "1") : Map.of("sub", "1", "exp", expiration);
        return new Jwt("jeton", null, expiration, Map.of("alg", "HS256"), claims);
    }

    @Test
    void laValidationRefuseUnJetonAPartirDeSonExpirationExacte() {
        HorlogeReglable horloge = new HorlogeReglable();
        Instant expiration = HorlogeReglable.DEPART.plus(Duration.ofHours(8));
        var validateur = SecurityConfig.expirationStricte(horloge);

        horloge.regler(expiration.minusSeconds(1));
        assertThat(validateur.validate(jetonExpirantA(expiration)).hasErrors()).isFalse();

        horloge.regler(expiration);
        assertThat(validateur.validate(jetonExpirantA(expiration)).hasErrors()).isTrue();
    }

    @Test
    void laValidationRefuseUnJetonSansExpiration() {
        var validateur = SecurityConfig.expirationStricte(new HorlogeReglable());

        assertThat(validateur.validate(jetonExpirantA(null)).hasErrors()).isTrue();
    }
}
