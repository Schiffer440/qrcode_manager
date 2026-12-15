package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.repository.CompteRepository;
import com.example.qrcode_manager.repository.EleveRepository;
import com.example.qrcode_manager.repository.PromotionRepository;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Connexion, compte connecté et droits par rôle (ADR 0011), contre une vraie base PostgreSQL.
 *
 * <p>Chaque test crée ses comptes avec un mail unique et les supprime après : la base locale
 * de développement (make db) n'est jamais vidée, et la limite de tentatives (en mémoire,
 * par mail) ne déborde pas d'un test sur l'autre.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerTest {

    private static final String MOT_DE_PASSE = "motdepasse-de-test";

    @Autowired private MockMvc mvc;
    @Autowired private CompteRepository comptes;
    @Autowired private EleveRepository eleves;
    @Autowired private PromotionRepository promotions;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtEncoder jwtEncoder;

    private final List<Eleve> elevesCrees = new ArrayList<>();
    private final List<Compte> comptesCrees = new ArrayList<>();
    private final List<Promotion> promotionsCreees = new ArrayList<>();
    private final List<String> mailsCrees = new ArrayList<>();

    @AfterEach
    void nettoyer() {
        eleves.deleteAll(elevesCrees);
        mailsCrees.forEach(mail -> comptes.findByMailIgnoreCase(mail).ifPresent(comptesCrees::add));
        comptes.deleteAll(comptesCrees);
        promotions.deleteAll(promotionsCreees);
    }

    // ---------------------------------------------------------------- outils

    private static String mailUnique() {
        return "test-" + UUID.randomUUID() + "@ecole.fr";
    }

    private Compte creerCompte(String role) {
        Compte compte = new Compte();
        compte.setRole(role);
        compte.setNom("Test");
        compte.setPrenom("Compte");
        compte.setMail(mailUnique());
        compte.setPasswordHash(passwordEncoder.encode(MOT_DE_PASSE));
        comptesCrees.add(comptes.save(compte));
        return compte;
    }

    private static String corpsLogin(String mail, String motDePasse) {
        return "{\"mail\":\"" + mail + "\",\"motDePasse\":\"" + motDePasse + "\"}";
    }

    private MvcResult login(String mail, String motDePasse) throws Exception {
        return mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(corpsLogin(mail, motDePasse)))
            .andReturn();
    }

    private String jetonDe(Compte compte) throws Exception {
        MvcResult resultat = login(compte.getMail(), MOT_DE_PASSE);
        assertThat(resultat.getResponse().getStatus()).isEqualTo(200);
        return JsonPath.read(resultat.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.token");
    }

    private int statutMe(String jeton) throws Exception {
        return mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + jeton))
            .andReturn().getResponse().getStatus();
    }

    private static JwtClaimsSet claims(Compte compte, Instant expiration) {
        return JwtClaimsSet.builder()
            .subject(String.valueOf(compte.getId()))
            .claim("role", compte.getRole())
            .issuedAt(expiration.minus(Duration.ofHours(8)))
            .expiresAt(expiration)
            .build();
    }

    private static String base64Url(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- connexion

    @Test
    void connecteAvecLeBonMotDePasse() throws Exception {
        Compte prof = creerCompte("PROF");

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(corpsLogin(prof.getMail(), MOT_DE_PASSE)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty())
            .andExpect(jsonPath("$.compte.id").value(prof.getId()))
            .andExpect(jsonPath("$.compte.role").value("PROF"))
            .andExpect(jsonPath("$.compte.mail").value(prof.getMail()))
            .andExpect(jsonPath("$.compte.promotion").doesNotExist());
    }

    @Test
    void neRenvoieJamaisLeMotDePasse() throws Exception {
        Compte prof = creerCompte("PROF");

        String corps = login(prof.getMail(), MOT_DE_PASSE).getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(corps).doesNotContain("mdp", "motDePasse", "passwordHash", "$2a$", "$2b$", MOT_DE_PASSE);
    }

    @Test
    void ignoreLaCasseEtLesEspacesDuMail() throws Exception {
        Compte prof = creerCompte("PROF");

        assertThat(login("  " + prof.getMail().toUpperCase() + " ", MOT_DE_PASSE).getResponse().getStatus())
            .isEqualTo(200);
    }

    @Test
    void refuseUnMauvaisMotDePasseEn401() throws Exception {
        Compte prof = creerCompte("PROF");

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(corpsLogin(prof.getMail(), "mauvais-mot-de-passe")))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.status").value(401))
            .andExpect(jsonPath("$.title").value("Identifiants invalides"))
            .andExpect(jsonPath("$.token").doesNotExist());
    }

    @Test
    void repondPareilPourUnMailInconnuEtUnMauvaisMotDePasse() throws Exception {
        Compte prof = creerCompte("PROF");

        MvcResult mauvaisMotDePasse = login(prof.getMail(), "mauvais-mot-de-passe");
        MvcResult mailInconnu = login(mailUnique(), "mauvais-mot-de-passe");

        assertThat(mailInconnu.getResponse().getStatus()).isEqualTo(mauvaisMotDePasse.getResponse().getStatus());
        assertThat(mailInconnu.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .isEqualTo(mauvaisMotDePasse.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void refuseUnAncienMotDePasseStockeEnClair() throws Exception {
        Compte ancien = creerCompte("PROF");
        ancien.setPasswordHash(MOT_DE_PASSE); // tel que l'enregistrait le back avant BCrypt
        comptes.save(ancien);

        assertThat(login(ancien.getMail(), MOT_DE_PASSE).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void refuseUnMotDePasseTropLongPourBCryptSansErreurServeur() throws Exception {
        Compte prof = creerCompte("PROF");

        assertThat(login(prof.getMail(), "é".repeat(40)).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void refuseUnCorpsIncompletEn400() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"mail\":\"\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void bloqueEn429ApresCinqEchecsMemeAvecLeBonMotDePasse() throws Exception {
        Compte prof = creerCompte("PROF");
        for (int i = 0; i < 5; i++) {
            assertThat(login(prof.getMail(), "mauvais-" + i).getResponse().getStatus()).isEqualTo(401);
        }

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(corpsLogin(prof.getMail(), MOT_DE_PASSE)))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.status").value(429))
            .andExpect(jsonPath("$.token").doesNotExist());
    }

    // ---------------------------------------------------------------- compte connecté

    @Test
    void meRenvoieLeCompteDuJeton() throws Exception {
        Compte prof = creerCompte("PROF");

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + jetonDe(prof)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(prof.getId()))
            .andExpect(jsonPath("$.role").value("PROF"));
    }

    @Test
    void meDonneLaPromotionDUnEtudiant() throws Exception {
        Compte etudiant = creerCompte("ETUDIANT");
        Promotion promo = new Promotion();
        promo.setNom("Promo de test");
        promotionsCreees.add(promotions.save(promo));
        Eleve eleve = new Eleve();
        eleve.setCompte(etudiant);
        eleve.setPromotion(promo);
        elevesCrees.add(eleves.save(eleve));

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + jetonDe(etudiant)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.promotion.id").value(promo.getId()))
            .andExpect(jsonPath("$.promotion.nom").value("Promo de test"));
    }

    @Test
    void meSansJetonRenvoie401AuFormatProblemDetails() throws Exception {
        mvc.perform(get("/api/auth/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.status").value(401))
            .andExpect(jsonPath("$.title").value("Non connecté"));
    }

    @Test
    void refuseUnJetonIllisible() throws Exception {
        assertThat(statutMe("pas-un-jeton")).isEqualTo(401);
    }

    @Test
    void refuseUnJetonExpire() throws Exception {
        Compte prof = creerCompte("PROF");
        String expire = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims(prof, Instant.now().minusSeconds(1))))
            .getTokenValue();

        assertThat(statutMe(expire)).isEqualTo(401);
    }

    @Test
    void refuseUnJetonSigneAvecUneAutreCle() throws Exception {
        Compte prof = creerCompte("PROF");
        SecretKeySpec autreCle = new SecretKeySpec(
            "une-autre-cle-que-celle-du-serveur-0123456789".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        String falsifie = NimbusJwtEncoder.withSecretKey(autreCle).build()
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                claims(prof, Instant.now().plus(Duration.ofHours(1)))))
            .getTokenValue();

        assertThat(statutMe(falsifie)).isEqualTo(401);
    }

    @Test
    void refuseUnJetonNonSigneAlgNone() throws Exception {
        Compte admin = creerCompte("ADMIN");
        long expiration = Instant.now().plus(Duration.ofHours(1)).getEpochSecond();
        String nonSigne = base64Url("{\"alg\":\"none\"}") + "."
            + base64Url("{\"sub\":\"" + admin.getId() + "\",\"role\":\"ADMIN\",\"exp\":" + expiration + "}") + ".";

        assertThat(statutMe(nonSigne)).isEqualTo(401);
    }

    @Test
    void refuseLeJetonDUnCompteSupprime() throws Exception {
        Compte prof = creerCompte("PROF");
        String jeton = jetonDe(prof);
        comptes.delete(prof);
        comptesCrees.remove(prof);

        assertThat(statutMe(jeton)).isEqualTo(401);
    }

    // ---------------------------------------------------------------- droits par rôle

    @Test
    void lesRoutesProtegeesRefusentSansJeton() throws Exception {
        mvc.perform(get("/api/comptes")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/cours")).andExpect(status().isUnauthorized());
    }

    @Test
    void unEtudiantNePeutPasAdministrerLesComptes() throws Exception {
        Compte etudiant = creerCompte("ETUDIANT");

        mvc.perform(get("/api/comptes").header("Authorization", "Bearer " + jetonDe(etudiant)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void unProfNePeutPasCreerDeCompteAdmin() throws Exception {
        Compte prof = creerCompte("PROF");
        String mail = mailUnique();
        mailsCrees.add(mail);

        mvc.perform(post("/api/comptes").header("Authorization", "Bearer " + jetonDe(prof))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"ADMIN\",\"nom\":\"X\",\"prenom\":\"Y\",\"mail\":\"" + mail
                    + "\",\"motDePasse\":\"motdepasse\"}"))
            .andExpect(status().isForbidden());
        assertThat(comptes.findByMailIgnoreCase(mail)).isEmpty();
    }

    @Test
    void unAdminCreeUnCompteDontLeMotDePasseEstHacheEtUtilisable() throws Exception {
        Compte admin = creerCompte("ADMIN");
        String mail = mailUnique();
        mailsCrees.add(mail);

        mvc.perform(post("/api/comptes").header("Authorization", "Bearer " + jetonDe(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"prof\",\"nom\":\"Martin\",\"prenom\":\"Alain\",\"mail\":\"" + mail
                    + "\",\"motDePasse\":\"motdepasse\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.role").value("PROF"));

        Compte cree = comptes.findByMailIgnoreCase(mail).orElseThrow();
        assertThat(cree.getPasswordHash()).startsWith("$2").isNotEqualTo("motdepasse");
        assertThat(login(mail, "motdepasse").getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void refuseUnRoleInconnuALaCreation() throws Exception {
        Compte admin = creerCompte("ADMIN");
        String mail = mailUnique();
        mailsCrees.add(mail);

        mvc.perform(post("/api/comptes").header("Authorization", "Bearer " + jetonDe(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"SUPERADMIN\",\"nom\":\"X\",\"prenom\":\"Y\",\"mail\":\"" + mail
                    + "\",\"motDePasse\":\"motdepasse\"}"))
            .andExpect(status().isBadRequest());
        assertThat(comptes.findByMailIgnoreCase(mail)).isEmpty();
    }

    @Test
    void laSondeDeSanteResteAccessibleSansJeton() throws Exception {
        mvc.perform(get("/api/actuator/health")).andExpect(status().isOk());
    }
}
