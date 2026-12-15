package com.example.qrcode_manager.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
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
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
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
 *   <li>Les rôles sont vérifiés ici, route par route. Le contrôle de propriété (un prof n'agit que sur
 *       ses cours, un étudiant que sur sa ligne) reste à faire dans les services.</li>
 *   <li>Les refus (401, 403) suivent le format problem details (RFC 9457), lu par le front.</li>
 * </ul>
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    /** Taille minimale du secret HMAC : HS256 demande une clé d'au moins 256 bits. */
    static final int TAILLE_MIN_SECRET = 32;

    /** Nom du claim qui porte le rôle du compte (ETUDIANT, PROF ou ADMIN). */
    public static final String CLAIM_ROLE = "role";

    @Bean
    public SecurityFilterChain filtreSecurite(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            // Reprend la configuration CORS de WebConfig (front Angular en dev sur :4200).
            .cors(Customizer.withDefaults())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(routes -> routes
                // Public
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers("/api/actuator/health", "/api/actuator/health/**").permitAll()
                // Page d'erreur interne de Spring : sans elle, une 400 ou une 404 deviendrait une 401.
                .requestMatchers("/error").permitAll()
                // Administration des comptes et des référentiels
                .requestMatchers("/api/comptes/**", "/api/profs/**", "/api/eleves/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/promotions/**", "/api/salles/**").authenticated()
                .requestMatchers("/api/promotions/**", "/api/salles/**").hasRole("ADMIN")
                // Signature par l'étudiant. Attention : la route prend encore l'id de l'élève dans l'URL,
                // il faut vérifier dans le service que c'est bien celui du jeton (ADR 0011).
                .requestMatchers(HttpMethod.PUT, "/api/emargements/*/eleves/*/signer").hasRole("ETUDIANT")
                // Lecture des cours : tout compte connecté ; tout le reste (création, feuille) : formateur.
                .requestMatchers(HttpMethod.GET, "/api/cours", "/api/cours/*").authenticated()
                .requestMatchers("/api/cours/**", "/api/emargements/**").hasRole("PROF")
                .anyRequest().authenticated())
            .oauth2ResourceServer(rs -> rs
                .jwt(jwt -> jwt.jwtAuthenticationConverter(convertisseurRoles()))
                .authenticationEntryPoint(nonAuthentifie())
                .accessDeniedHandler(accesRefuse()))
            .exceptionHandling(e -> e
                .authenticationEntryPoint(nonAuthentifie())
                .accessDeniedHandler(accesRefuse()));
        return http.build();
    }

    /** BCrypt, coût par défaut (10). Le hachage se fait ici, jamais dans le front. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Clé HMAC dérivée de JWT_SECRET. Refuse de démarrer avec un secret absent ou trop court. */
    @Bean
    public SecretKey cleJwt(JwtProperties proprietes) {
        String secret = proprietes.secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < TAILLE_MIN_SECRET) {
            throw new IllegalStateException(
                "JWT_SECRET absent ou trop court (" + TAILLE_MIN_SECRET + " octets minimum). "
                    + "Générer une valeur avec : openssl rand -base64 48");
        }
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey cleJwt) {
        return NimbusJwtEncoder.withSecretKey(cleJwt).build();
    }

    /**
     * Vérifie la signature (HS256 imposé : un jeton « alg: none » ou signé autrement est refusé),
     * la présence d'une expiration et sa date, sans tolérance, avec l'horloge injectée.
     */
    @Bean
    public JwtDecoder jwtDecoder(SecretKey cleJwt, Clock clock) {
        NimbusJwtDecoder decodeur = NimbusJwtDecoder.withSecretKey(cleJwt)
            .macAlgorithm(MacAlgorithm.HS256)
            .build();
        JwtTimestampValidator dates = new JwtTimestampValidator(Duration.ZERO);
        dates.setClock(clock);
        decodeur.setJwtValidator(new DelegatingOAuth2TokenValidator<Jwt>(
            new JwtClaimValidator<Object>(JwtClaimNames.EXP, Objects::nonNull),
            new JwtClaimValidator<Object>(JwtClaimNames.SUB, Objects::nonNull),
            dates));
        return decodeur;
    }

    /** Le claim « role » (ex. PROF) devient l'autorité ROLE_PROF, testée par hasRole("PROF"). */
    private static JwtAuthenticationConverter convertisseurRoles() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName(CLAIM_ROLE);
        roles.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter convertisseur = new JwtAuthenticationConverter();
        convertisseur.setJwtGrantedAuthoritiesConverter(roles);
        return convertisseur;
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
