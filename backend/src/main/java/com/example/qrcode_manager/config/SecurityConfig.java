package com.example.qrcode_manager.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.Set;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Authentification et droits par rôle (ADR 0011).
 *
 * <ul>
 *   <li>API sans état : chaque requête porte un jeton JWT signé HMAC dans {@code Authorization: Bearer}.
 *       Pas de session ni de cookie, donc pas de CSRF à gérer.</li>
 *   <li>Les rôles sont vérifiés ici, route par route, à partir du compte relu en base à chaque requête
 *       ({@link ConvertisseurJetonCompte}). Toute route non listée est refusée.</li>
 *   <li>Le contrôle de propriété (un prof n'agit que sur ses cours, un étudiant que sur sa ligne)
 *       reste à faire dans les services.</li>
 *   <li>Les refus (401, 403) suivent le format problem details (RFC 9457), lu par le front.</li>
 * </ul>
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    /** Taille minimale du secret HMAC : HS256 demande une clé d'au moins 256 bits. */
    static final int TAILLE_MIN_SECRET = 32;

    /**
     * Secrets déjà publiés dans l'historique git (ancienne valeur par défaut de docker-compose.yml
     * et .env.example, commit cc99782) : refusés au démarrage, même s'ils ont la bonne longueur.
     */
    static final Set<String> SECRETS_PUBLICS = Set.of("secret-de-dev-local-uniquement-ne-jamais-deployer");

    /** Nom du claim qui porte le rôle du compte, pour information (les droits viennent de la base). */
    public static final String CLAIM_ROLE = "role";

    /** Route publique du scan du QR code de signature (ADR 0016). */
    static final String ROUTE_SCAN_QR = "/api/qr-signature/scan";

    @Bean
    public SecurityFilterChain filtreSecurite(HttpSecurity http, ConvertisseurJetonCompte convertisseur)
            throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            // Reprend la configuration CORS de WebConfig (front Angular en dev sur :4200).
            .cors(Customizer.withDefaults())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(routes -> routes
                // Public
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                // Scan du QR code de signature par le téléphone, avant connexion (ADR 0016) : n'échange
                // qu'un jeton signé contre un laissez-passer, sans rien lire ni écrire en base.
                .requestMatchers(HttpMethod.POST, ROUTE_SCAN_QR).permitAll()
                .requestMatchers("/api/actuator/health", "/api/actuator/health/**").permitAll()
                // Page d'erreur interne de Spring : sans elle, une 400 ou une 404 deviendrait une 401.
                .requestMatchers("/error").permitAll()
                // Compte connecté, quel que soit son rôle
                .requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
                // Administration des comptes et des référentiels
                .requestMatchers("/api/comptes/**", "/api/profs/**", "/api/eleves/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/promotions/**", "/api/salles/**").authenticated()
                .requestMatchers("/api/promotions/**", "/api/salles/**").hasRole("ADMIN")
                // Espace de l'élève : ses signatures attendues et son historique, élève tiré du jeton.
                .requestMatchers(HttpMethod.GET, "/api/me/demandes-signature", "/api/me/emargements").hasRole("ETUDIANT")
                // Signature depuis l'application (ADR 0009) : avant la règle PROF de /api/cours/**, qui l'engloberait.
                .requestMatchers(HttpMethod.POST, "/api/cours/*/signature").hasRole("ETUDIANT")
                // QR code de la fenêtre de signature (ADR 0016) : jeton affiché sur l'ordinateur, puis
                // vérification du laissez-passer sur le téléphone. Même raison de placement.
                .requestMatchers(HttpMethod.GET, "/api/cours/*/qr-signature").hasRole("ETUDIANT")
                .requestMatchers(HttpMethod.POST, "/api/cours/*/qr-signature/verification").hasRole("ETUDIANT")
                // Espace du formateur (lecture) : ses promos et leurs élèves, formateur tiré du jeton.
                .requestMatchers(HttpMethod.GET, "/api/me/promotions", "/api/me/promotions/*/eleves").hasRole("PROF")
                // Lecture des cours : tout compte connecté, filtrée par CoursService (ses cours, ceux de sa promo) ;
                // planification (création, modification, suppression) : administration seulement (ADR 0013) ;
                // tout le reste (feuille : ouverture, pointage, demande de signature, validation…) : formateur,
                // et seulement sur ses propres cours (vérifié par EmargementService).
                .requestMatchers(HttpMethod.GET, "/api/cours", "/api/cours/*").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/cours").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/cours/*").hasRole("ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/cours/*").hasRole("ADMIN")
                .requestMatchers("/api/cours/**", "/api/emargements/**").hasRole("PROF")
                // Tout le reste est refusé : une nouvelle route doit être ajoutée ici volontairement,
                // avec son rôle, plutôt que d'être ouverte par défaut à n'importe quel compte connecté.
                .anyRequest().denyAll())
            .oauth2ResourceServer(rs -> rs
                .bearerTokenResolver(jetonSaufScanQr())
                .jwt(jwt -> jwt.jwtAuthenticationConverter(convertisseur))
                .authenticationEntryPoint(nonAuthentifie())
                .accessDeniedHandler(accesRefuse()))
            .exceptionHandling(e -> e
                .authenticationEntryPoint(nonAuthentifie())
                .accessDeniedHandler(accesRefuse()));
        return http.build();
    }

    /**
     * Lit le jeton de connexion de l'en-tête, sauf sur la route publique du scan : un téléphone qui garde un
     * jeton expiré recevrait sinon une 401 sur une route qui n'en a pas besoin.
     */
    static BearerTokenResolver jetonSaufScanQr() {
        DefaultBearerTokenResolver parDefaut = new DefaultBearerTokenResolver();
        return requete -> ROUTE_SCAN_QR.equals(requete.getRequestURI()) ? null : parDefaut.resolve(requete);
    }

    /** BCrypt, coût par défaut (10). Le hachage se fait ici, jamais dans le front. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Clé HMAC dérivée de JWT_SECRET. Refuse de démarrer avec un secret absent, trop court, ou
     * public (valeur déjà parue dans le dépôt) : avec lui, n'importe qui fabriquerait des jetons.
     */
    @Bean
    public SecretKey cleJwt(JwtProperties proprietes) {
        String secret = proprietes.secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < TAILLE_MIN_SECRET) {
            throw new IllegalStateException(
                "JWT_SECRET absent ou trop court (" + TAILLE_MIN_SECRET + " octets minimum). "
                    + "Lancer make setup, ou générer une valeur avec : openssl rand -base64 48");
        }
        if (SECRETS_PUBLICS.contains(secret.trim())) {
            throw new IllegalStateException(
                "JWT_SECRET est une valeur publique (parue dans le dépôt git) : en générer une nouvelle "
                    + "avec make setup ou openssl rand -base64 48");
        }
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey cleJwt) {
        return NimbusJwtEncoder.withSecretKey(cleJwt).build();
    }

    /**
     * Vérifie la signature (HS256 imposé : un jeton « alg: none » ou signé autrement est refusé),
     * la présence de {@code sub} et {@code exp}, et les dates avec l'horloge injectée.
     */
    @Bean
    public JwtDecoder jwtDecoder(SecretKey cleJwt, Clock clock) {
        NimbusJwtDecoder decodeur = NimbusJwtDecoder.withSecretKey(cleJwt)
            .macAlgorithm(MacAlgorithm.HS256)
            .build();
        // nbf (« pas avant ») éventuel, sans tolérance.
        JwtTimestampValidator dates = new JwtTimestampValidator(Duration.ZERO);
        dates.setClock(clock);
        decodeur.setJwtValidator(new DelegatingOAuth2TokenValidator<Jwt>(
            new JwtClaimValidator<Object>(JwtClaimNames.SUB, Objects::nonNull),
            expirationStricte(clock),
            dates));
        return decodeur;
    }

    /**
     * Refuse un jeton sans expiration, ou dont l'expiration est atteinte : à l'instant exact de
     * {@code exp}, le jeton n'est déjà plus valable (RFC 7519, § 4.1.4 : « on or after which the JWT
     * MUST NOT be accepted »). Le {@link JwtTimestampValidator} de Spring, lui, l'accepte encore
     * pendant cette dernière seconde.
     */
    static OAuth2TokenValidator<Jwt> expirationStricte(Clock clock) {
        OAuth2Error expire = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "Jeton expiré ou sans expiration", null);
        return jeton -> jeton.getExpiresAt() != null && clock.instant().isBefore(jeton.getExpiresAt())
            ? OAuth2TokenValidatorResult.success()
            : OAuth2TokenValidatorResult.failure(expire);
    }

    /** 401 : jeton absent, invalide ou expiré. */
    private static AuthenticationEntryPoint nonAuthentifie() {
        return (requete, reponse, exception) -> {
            reponse.setHeader("WWW-Authenticate", "Bearer");
            ecrireProbleme(reponse, HttpStatus.UNAUTHORIZED, "Non connecté",
                "Connectez-vous pour accéder à cette ressource");
        };
    }

    /** 403 : connecté, mais avec un rôle qui n'a pas accès à cette route. */
    private static AccessDeniedHandler accesRefuse() {
        return (requete, reponse, exception) ->
            ecrireProbleme(reponse, HttpStatus.FORBIDDEN, "Accès refusé",
                "Votre compte n'a pas accès à cette ressource");
    }

    /**
     * Écrit une réponse problem details. Le titre et le détail sont des constantes de cette classe,
     * jamais une donnée de la requête : pas d'échappement JSON à gérer.
     */
    private static void ecrireProbleme(HttpServletResponse reponse, HttpStatus statut, String titre, String detail)
            throws IOException {
        reponse.setStatus(statut.value());
        reponse.setContentType("application/problem+json");
        reponse.setCharacterEncoding(StandardCharsets.UTF_8.name());
        reponse.getWriter().write(
            "{\"status\":" + statut.value() + ",\"title\":\"" + titre + "\",\"detail\":\"" + detail + "\"}");
    }
}
