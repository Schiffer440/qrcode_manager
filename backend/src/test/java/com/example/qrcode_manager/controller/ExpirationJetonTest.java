package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.repository.CompteRepository;
import com.example.qrcode_manager.testing.HorlogeReglable;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Durée de vie et contenu du jeton (ADR 0011), avec une horloge réglable à la place de l'horloge
 * réelle : elle est injectée partout (émission du jeton, validation, limiteur).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ExpirationJetonTest.Horloge.class)
class ExpirationJetonTest {

    @TestConfiguration
    static class Horloge {
        @Bean
        @Primary
        HorlogeReglable horlogeReglable() {
            return new HorlogeReglable();
        }
    }

    private static final String MOT_DE_PASSE = "motdepasse-de-test";
    private static final Duration DUREE = Duration.ofHours(8);

    @Autowired private MockMvc mvc;
    @Autowired private HorlogeReglable horloge;
    @Autowired private CompteRepository comptes;
    @Autowired private PasswordEncoder passwordEncoder;

    private Compte compte;
    private String jeton;

    @BeforeEach
    void connecterADepart() throws Exception {
        horloge.regler(HorlogeReglable.DEPART);
        compte = new Compte();
        compte.setRole("PROF");
        compte.setNom("Test");
        compte.setPrenom("Expiration");
        compte.setMail("test-" + UUID.randomUUID() + "@ecole.fr");
        compte.setPasswordHash(passwordEncoder.encode(MOT_DE_PASSE));
        comptes.save(compte);

        String corps = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"mail\":\"" + compte.getMail() + "\",\"motDePasse\":\"" + MOT_DE_PASSE + "\"}"))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        jeton = JsonPath.read(corps, "$.token");
    }

    @AfterEach
    void nettoyer() {
        comptes.delete(compte);
    }

    private int statutMe() throws Exception {
        return mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + jeton))
            .andReturn().getResponse().getStatus();
    }

    private static Map<String, Object> partie(String jeton, int index) {
        String json = new String(Base64.getUrlDecoder().decode(jeton.split("\\.")[index]), StandardCharsets.UTF_8);
        return JsonPath.read(json, "$");
    }

    @Test
    void leJetonEstValableUneSecondeAvantHuitHeures() throws Exception {
        horloge.regler(HorlogeReglable.DEPART.plus(DUREE).minusSeconds(1));

        assertThat(statutMe()).isEqualTo(200);
    }

    /** Décision : à 8 h pile, le jeton est déjà expiré (RFC 7519, § 4.1.4). */
    @Test
    void leJetonEstRefuseAHuitHeuresPile() throws Exception {
        horloge.regler(HorlogeReglable.DEPART.plus(DUREE));

        assertThat(statutMe()).isEqualTo(401);
    }

    @Test
    void leJetonEstRefuseApresHuitHeures() throws Exception {
        horloge.regler(HorlogeReglable.DEPART.plus(DUREE).plusSeconds(1));

        assertThat(statutMe()).isEqualTo(401);
    }

    /** Un JWT est lisible par quiconque le détient : rien d'autre que l'id, le rôle et les dates. */
    @Test
    void leJetonNeContientQueSubRoleIatExp() {
        Map<String, Object> entete = partie(jeton, 0);
        Map<String, Object> claims = partie(jeton, 1);

        assertThat(entete).containsEntry("alg", "HS256");
        assertThat(claims).containsOnlyKeys("sub", "role", "iat", "exp");
        assertThat(claims).containsEntry("sub", String.valueOf(compte.getId()));
        assertThat(claims).containsEntry("role", "PROF");
        long iat = ((Number) claims.get("iat")).longValue();
        long exp = ((Number) claims.get("exp")).longValue();
        assertThat(iat).isEqualTo(HorlogeReglable.DEPART.getEpochSecond());
        assertThat(exp - iat).isEqualTo(DUREE.toSeconds());
    }
}
