package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.repository.CompteRepository;
import com.example.qrcode_manager.repository.EleveRepository;
import com.example.qrcode_manager.repository.PromotionRepository;
import com.example.qrcode_manager.service.LimiteurTentativesConnexion;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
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
    @Autowired private Clock clock;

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
        return creerCompte(role, mailUnique());
    }

    private Compte creerCompte(String role, String mail) {
        Compte compte = new Compte();
        compte.setRole(role);
        compte.setNom("Test");
        compte.setPrenom("Compte");
        compte.setMail(mail);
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

    /**
     * On vérifie les clés exactes plutôt que l'absence d'un mot dans le texte : le jeton, aléatoire,
     * pourrait contenir « mdp » par hasard et faire échouer le test sans raison.
     */
    @Test
    void neRenvoieJamaisLeMotDePasseALaConnexion() throws Exception {
        Compte prof = creerCompte("PROF");

        String corps = login(prof.getMail(), MOT_DE_PASSE).getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(JsonPath.<Map<String, Object>>read(corps, "$")).containsOnlyKeys("token", "compte");
        assertThat(JsonPath.<Map<String, Object>>read(corps, "$.compte"))
            .containsOnlyKeys("id", "role", "nom", "prenom", "mail", "promotion");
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
    void bloqueEn429ApresCinqTentativesMemeAvecLeBonMotDePasse() throws Exception {
        Compte prof = creerCompte("PROF");
        for (int i = 0; i < LimiteurTentativesConnexion.MAX_TENTATIVES; i++) {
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
            .andExpect(header().string("WWW-Authenticate", "Bearer"))
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(jsonPath("$.status").value(401))
            .andExpect(jsonPath("$.title").value("Non connecté"))
            .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    @Test
    void refuseUnJetonIllisible() throws Exception {
        assertThat(statutMe("pas-un-jeton")).isEqualTo(401);
    }

    @Test
    void refuseUnJetonExpire() throws Exception {
        Compte prof = creerCompte("PROF");
        String expire = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims(prof, clock.instant().minusSeconds(1))))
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
                claims(prof, clock.instant().plus(Duration.ofHours(1)))))
            .getTokenValue();

        assertThat(statutMe(falsifie)).isEqualTo(401);
    }

    @Test
    void refuseUnJetonNonSigneAlgNone() throws Exception {
        Compte admin = creerCompte("ADMIN");
        long expiration = clock.instant().plus(Duration.ofHours(1)).getEpochSecond();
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
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(jsonPath("$.status").value(403))
            .andExpect(jsonPath("$.detail").isNotEmpty());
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
                .content("{\"role\":\"admin\",\"nom\":\"Martin\",\"prenom\":\"Alain\",\"mail\":\"" + mail
                    + "\",\"motDePasse\":\"motdepasse\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.role").value("ADMIN"));

        Compte cree = comptes.findByMailIgnoreCase(mail).orElseThrow();
        assertThat(cree.getPasswordHash()).startsWith("$2").isNotEqualTo("motdepasse");
        assertThat(login(mail, "motdepasse").getResponse().getStatus()).isEqualTo(200);
    }

    /** Un formateur ou un élève créé ici n'aurait pas de fiche : il passe par /api/profs ou /api/eleves. */
    @ParameterizedTest
    @CsvSource({"PROF", "ETUDIANT"})
    void neCreeQueDesComptesAdminSurCetteRoute(String role) throws Exception {
        Compte admin = creerCompte("ADMIN");
        String mail = mailUnique();
        mailsCrees.add(mail);

        mvc.perform(post("/api/comptes").header("Authorization", "Bearer " + jetonDe(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"" + role + "\",\"nom\":\"X\",\"prenom\":\"Y\",\"mail\":\"" + mail
                    + "\",\"motDePasse\":\"motdepasse\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.role").isNotEmpty());
        assertThat(comptes.findByMailIgnoreCase(mail)).isEmpty();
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

    // ---------------------------------------------------------------- limite de tentatives (relectures)

    private void echouer(String mail) throws Exception {
        assertThat(login(mail, "mauvais-mot-de-passe").getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void lesVariantesDeCasseDuMailPartagentLeCompteur() throws Exception {
        Compte prof = creerCompte("PROF");
        String mail = prof.getMail();
        echouer(mail.toUpperCase());
        echouer(" " + mail + " ");
        echouer(Character.toUpperCase(mail.charAt(0)) + mail.substring(1));
        echouer(mail);
        echouer(mail.toUpperCase() + " ");

        assertThat(login(mail, MOT_DE_PASSE).getResponse().getStatus()).isEqualTo(429);
    }

    /**
     * PostgreSQL met « ı » (i sans point) en majuscule en « I » : « ınes@… » retrouve le compte
     * « ines@… ». Le compteur est celui du compte, pas du texte saisi, sinon chaque variante
     * donnerait 5 essais de plus (relecture de sécurité).
     */
    @Test
    void lesVariantesUnicodeDuMailPartagentLeCompteur() throws Exception {
        Compte etudiant = creerCompte("ETUDIANT", "ines-" + UUID.randomUUID() + "@ecole.fr");
        String variante = etudiant.getMail().replaceFirst("i", "ı");
        for (int i = 0; i < LimiteurTentativesConnexion.MAX_TENTATIVES; i++) {
            echouer(variante);
        }

        assertThat(login(etudiant.getMail(), MOT_DE_PASSE).getResponse().getStatus()).isEqualTo(429);
    }

    /** Sinon, le 429 ne viendrait que pour les mails qui ont un compte, et les révélerait. */
    @Test
    void unMailInconnuEstBloqueCommeUnMailConnu() throws Exception {
        String inconnu = mailUnique();
        for (int i = 0; i < LimiteurTentativesConnexion.MAX_TENTATIVES; i++) {
            echouer(inconnu);
        }

        assertThat(login(inconnu, "mauvais-mot-de-passe").getResponse().getStatus()).isEqualTo(429);
    }

    // ---------------------------------------------------------------- jetons incomplets

    private String jetonSigne(JwtClaimsSet claims) {
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    }

    private int statut(String route, String jeton) throws Exception {
        return mvc.perform(get(route).header("Authorization", "Bearer " + jeton)).andReturn().getResponse().getStatus();
    }

    /** Sans le contrôle de « exp », ce jeton signé serait valable pour toujours. */
    @Test
    void refuseUnJetonSansExpiration() throws Exception {
        Compte prof = creerCompte("PROF");
        String sansExpiration = jetonSigne(JwtClaimsSet.builder()
            .subject(String.valueOf(prof.getId())).claim("role", "PROF").issuedAt(clock.instant()).build());

        assertThat(statut("/api/promotions", sansExpiration)).isEqualTo(401);
    }

    @Test
    void refuseUnJetonSansSub() throws Exception {
        String sansSub = jetonSigne(JwtClaimsSet.builder()
            .claim("role", "ADMIN").issuedAt(clock.instant()).expiresAt(clock.instant().plus(Duration.ofHours(1)))
            .build());

        assertThat(statut("/api/promotions", sansSub)).isEqualTo(401);
    }

    // ---------------------------------------------------------------- compte relu à chaque requête

    @Test
    void unAdminSupprimeNePeutPlusAdministrer() throws Exception {
        Compte admin = creerCompte("ADMIN");
        String jeton = jetonDe(admin);
        comptes.delete(admin);
        comptesCrees.remove(admin);

        assertThat(statut("/api/comptes", jeton)).isEqualTo(401);
    }

    @Test
    void unAdminRetrogradePerdSesDroitsSansAttendreLaFinDuJeton() throws Exception {
        Compte admin = creerCompte("ADMIN");
        String jeton = jetonDe(admin);
        admin.setRole("ETUDIANT");
        comptes.save(admin);

        assertThat(statut("/api/comptes", jeton)).isEqualTo(403);
    }

    /**
     * Un rôle en minuscules ou inconnu ne peut plus être enregistré (contrainte compte_role_ck, migration V2) :
     * il ne peut donc pas donner de droits inattendus. La V2 a remis en majuscules les rôles existants.
     */
    @ParameterizedTest
    @CsvSource({"prof", "SUPERADMIN", "' ADMIN'"})
    void laBaseRefuseUnRoleEnMinusculesOuInconnu(String role) {
        assertThatThrownBy(() -> creerCompte(role)).isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---------------------------------------------------------------- matrice des rôles (ADR 0011)

    /**
     * Tableau des droits de l'ADR 0011, route par route. « OK » : la sécurité laisse passer (le
     * contrôleur répond alors 200, 400 ou 404 selon le corps et l'id, sans rien modifier : corps vides,
     * ids inexistants). « 403 » / « 401 » : refusé avant d'atteindre le contrôleur.
     */
    @ParameterizedTest(name = "{0} {1} {2} → {3}")
    @CsvSource({
        "ETUDIANT, GET,    /api/promotions,                                    OK",
        "ETUDIANT, POST,   /api/promotions,                                    403",
        "ETUDIANT, PUT,    /api/salles/999999999,                              403",
        "ETUDIANT, DELETE, /api/salles/999999999,                              403",
        "ETUDIANT, GET,    /api/comptes,                                       403",
        "ETUDIANT, GET,    /api/profs,                                         403",
        "ETUDIANT, GET,    /api/eleves,                                        403",
        "ETUDIANT, GET,    /api/cours,                                         OK",
        "ETUDIANT, POST,   /api/cours,                                         403",
        "ETUDIANT, DELETE, /api/cours/999999999,                               403",
        "ETUDIANT, POST,   /api/cours/999999999/signature,                     OK",
        "ETUDIANT, GET,    /api/me/demandes-signature,                         OK",
        "ETUDIANT, GET,    /api/me/emargements,                                OK",
        "ETUDIANT, POST,   /api/cours/999999999/ouverture,                     403",
        "ETUDIANT, GET,    /api/cours/999999999/emargements,                   403",
        "ETUDIANT, PATCH,  /api/emargements/999999999,                         403",
        "ETUDIANT, POST,   /api/cours/999999999/demande-signature,             403",
        "ETUDIANT, POST,   /api/cours/999999999/validation,                    403",
        "PROF,     POST,   /api/cours,                                         403",
        "PROF,     PUT,    /api/cours/999999999,                               403",
        "PROF,     DELETE, /api/cours/999999999,                               403",
        "PROF,     POST,   /api/cours/999999999/ouverture,                     OK",
        "PROF,     POST,   /api/cours/999999999/fermeture,                     OK",
        "PROF,     GET,    /api/cours/999999999/emargements,                   OK",
        "PROF,     PATCH,  /api/emargements/999999999,                         OK",
        "PROF,     POST,   /api/cours/999999999/demande-signature,             OK",
        "PROF,     POST,   /api/cours/999999999/validation,                    OK",
        "PROF,     POST,   /api/cours/999999999/signature,                     403",
        "PROF,     GET,    /api/me/demandes-signature,                         403",
        "PROF,     GET,    /api/me/emargements,                                403",
        "PROF,     POST,   /api/promotions,                                    403",
        "PROF,     GET,    /api/comptes,                                       403",
        "ADMIN,    GET,    /api/comptes,                                       OK",
        "ADMIN,    GET,    /api/profs,                                         OK",
        "ADMIN,    GET,    /api/eleves,                                        OK",
        "ADMIN,    POST,   /api/promotions,                                    OK",
        "ADMIN,    DELETE, /api/salles/999999999,                              OK",
        "ADMIN,    POST,   /api/cours,                                         OK",
        "ADMIN,    PUT,    /api/cours/999999999,                               OK",
        "ADMIN,    DELETE, /api/cours/999999999,                               OK",
        "ADMIN,    POST,   /api/cours/999999999/ouverture,                     403",
        "ADMIN,    GET,    /api/cours/999999999/emargements,                   403",
        "ADMIN,    PATCH,  /api/emargements/999999999,                         403",
        "ADMIN,    POST,   /api/cours/999999999/signature,                     403",
        "ADMIN,    GET,    /api/me/demandes-signature,                         403",
        "ANONYME,  GET,    /api/me/demandes-signature,                         401",
        "ANONYME,  POST,   /api/cours/999999999/signature,                     401",
        "ADMIN,    GET,    /api/route-inconnue,                                403",
        "ANONYME,  GET,    /api/promotions,                                    401",
        "ANONYME,  GET,    /api/cours,                                         401",
        "ANONYME,  POST,   /api/cours,                                         401",
        "ANONYME,  GET,    /api/route-inconnue,                                401",
    })
    void respecteLaMatriceDesRoles(String role, String methode, String route, String attendu) throws Exception {
        var requete = request(HttpMethod.valueOf(methode), route)
            .contentType(MediaType.APPLICATION_JSON).content("{}");
        if (!role.equals("ANONYME")) {
            requete.header("Authorization", "Bearer " + jetonDe(creerCompte(role)));
        }

        int statut = mvc.perform(requete).andReturn().getResponse().getStatus();

        if (attendu.equals("OK")) {
            assertThat(statut).as("la sécurité doit laisser passer").isNotIn(401, 403);
        } else {
            assertThat(statut).isEqualTo(Integer.parseInt(attendu));
        }
    }

    // ---------------------------------------------------------------- création de compte

    @Test
    void refuseALaCreationUnMotDePasseDePlusDe72Octets() throws Exception {
        Compte admin = creerCompte("ADMIN");
        String mail = mailUnique();
        mailsCrees.add(mail);

        mvc.perform(post("/api/comptes").header("Authorization", "Bearer " + jetonDe(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"PROF\",\"nom\":\"X\",\"prenom\":\"Y\",\"mail\":\"" + mail
                    + "\",\"motDePasse\":\"" + "é".repeat(40) + "\"}"))
            .andExpect(status().isBadRequest());
        assertThat(comptes.findByMailIgnoreCase(mail)).isEmpty();
    }

    @Test
    void lesRoutesDesComptesNeRenvoientJamaisLeMotDePasse() throws Exception {
        Compte admin = creerCompte("ADMIN");
        String jeton = jetonDe(admin);
        String mail = mailUnique();
        mailsCrees.add(mail);

        String cree = mvc.perform(post("/api/comptes").header("Authorization", "Bearer " + jeton)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"ADMIN\",\"nom\":\"X\",\"prenom\":\"Y\",\"mail\":\"" + mail
                    + "\",\"motDePasse\":\"motdepasse\"}"))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String liste = mvc.perform(get("/api/comptes").header("Authorization", "Bearer " + jeton))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(JsonPath.<Map<String, Object>>read(cree, "$"))
            .containsOnlyKeys("id", "role", "nom", "prenom", "mail");
        List<Map<String, Object>> comptesListes = JsonPath.read(liste, "$");
        assertThat(comptesListes).isNotEmpty()
            .allSatisfy(c -> assertThat(c).containsOnlyKeys("id", "role", "nom", "prenom", "mail"));
    }
}
