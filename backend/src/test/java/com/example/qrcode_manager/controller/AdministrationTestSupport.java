package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Cours;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Prof;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.entity.Salle;
import com.example.qrcode_manager.repository.CompteRepository;
import com.example.qrcode_manager.repository.CoursRepository;
import com.example.qrcode_manager.repository.EleveRepository;
import com.example.qrcode_manager.repository.ProfRepository;
import com.example.qrcode_manager.repository.PromotionRepository;
import com.example.qrcode_manager.repository.SalleRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Socle des tests de l'administration, contre une vraie base PostgreSQL (make db).
 *
 * <p>Chaque test tourne dans une transaction annulée à la fin ({@code @Transactional}) : MockMvc
 * exécute la requête dans le même thread, donc dans cette transaction. La base locale de
 * développement n'est jamais modifiée, et les données de démo qu'elle contient ne gênent pas :
 * noms, mails et numéros de salle des tests sont uniques.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
abstract class AdministrationTestSupport {

    static final String MOT_DE_PASSE = "motdepasse-de-test";

    @Autowired MockMvc mvc;
    @Autowired CompteRepository comptes;
    @Autowired ProfRepository profs;
    @Autowired EleveRepository eleves;
    @Autowired PromotionRepository promotions;
    @Autowired SalleRepository salles;
    @Autowired CoursRepository cours;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtEncoder jwtEncoder;
    @Autowired Clock clock;

    static String unique() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    static String mailUnique() {
        return "test-" + UUID.randomUUID() + "@ecole.fr";
    }

    /**
     * Numéro de salle libre : le plus grand numéro en base plus un. Lu dans la même transaction que le test,
     * il tient compte des salles qu'il vient de créer (un tirage au hasard pouvait entrer en collision).
     */
    int numeroSalleUnique() {
        return jdbc.queryForObject("select coalesce(max(numero), 0) + 1 from salle", Integer.class);
    }

    /** Compte enregistré directement en base, avec le mot de passe MOT_DE_PASSE. */
    Compte compte(String role) {
        Compte compte = new Compte();
        compte.setRole(role);
        compte.setNom("Test");
        compte.setPrenom("Compte");
        compte.setMail(mailUnique());
        compte.setPasswordHash(passwordEncoder.encode(MOT_DE_PASSE));
        return comptes.save(compte);
    }

    /** Jeton valide pour ce compte, comme celui de /api/auth/login (seul l'id du compte compte : le rôle est relu en base). */
    String jeton(Compte compte) {
        Instant maintenant = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .subject(String.valueOf(compte.getId()))
            .claim("role", compte.getRole())
            .issuedAt(maintenant)
            .expiresAt(maintenant.plus(Duration.ofHours(1)))
            .build();
        return "Bearer " + jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    }

    String jetonAdmin() {
        return jeton(compte("ADMIN"));
    }

    Promotion promotion() {
        return promotion(null);
    }

    Promotion promotion(Salle salle) {
        Promotion p = new Promotion();
        p.setNom("Promo de test " + unique());
        p.setSalle(salle);
        return promotions.save(p);
    }

    Salle salle() {
        Salle s = new Salle();
        s.setNumero(numeroSalleUnique());
        return salles.save(s);
    }

    Prof prof() {
        Prof prof = new Prof();
        prof.setCompte(compte("PROF"));
        return profs.save(prof);
    }

    Eleve eleve(Promotion promotion) {
        Eleve eleve = new Eleve();
        eleve.setCompte(compte("ETUDIANT"));
        eleve.setPromotion(promotion);
        return eleves.save(eleve);
    }

    Cours cours(Prof prof, Promotion promotion, Salle salle) {
        Cours c = new Cours();
        c.setNomCours("Cours de test");
        c.setJour(LocalDate.of(2026, 12, 15));
        c.setHeureDebut(LocalTime.of(9, 0));
        c.setHeureFin(LocalTime.of(12, 0));
        c.setProf(prof);
        c.setPromotion(promotion);
        c.setSalle(salle);
        return cours.save(c);
    }

    /**
     * Met l'élève sur une feuille d'émargement du cours, directement en SQL : plus court que de rejouer
     * l'ouverture de la feuille par l'API quand seul l'historique compte.
     */
    void inscrireSurUneFeuille(Eleve eleve, Cours c) {
        Long emargement = jdbc.queryForObject(
            "insert into emargement (date_creation, valide, cours) values (now(), false, ?) returning id", Long.class, c.getId());
        jdbc.update("insert into emargement_eleve (signe, eleve_id, emargement_id) values (false, ?, ?)", eleve.getId(), emargement);
    }

    /** Écrit en base et vide le cache JPA, pour relire ce que la base contient vraiment (ex. on delete set null). */
    void relireDepuisLaBase() {
        em.flush();
        em.clear();
    }

    int statutConnexion(String mail, String motDePasse) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"mail\":\"" + mail + "\",\"motDePasse\":\"" + motDePasse + "\"}"))
            .andReturn().getResponse().getStatus();
    }

    static <T> T lire(MvcResult resultat, String chemin) throws Exception {
        return JsonPath.read(resultat.getResponse().getContentAsString(StandardCharsets.UTF_8), chemin);
    }
}
