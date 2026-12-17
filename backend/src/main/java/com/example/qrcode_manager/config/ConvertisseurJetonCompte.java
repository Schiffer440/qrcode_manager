package com.example.qrcode_manager.config;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.repository.CompteRepository;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Transforme un jeton valide (signature et dates déjà vérifiées) en utilisateur connecté,
 * en relisant le compte en base à chaque requête :
 * <ul>
 *   <li>un compte supprimé depuis l'émission du jeton est refusé (401) ;</li>
 *   <li>le rôle vient de la base, pas du jeton : un rôle retiré prend effet immédiatement,
 *       sans attendre l'expiration du jeton (8 h).</li>
 * </ul>
 * Coût : une lecture par clé primaire par requête authentifiée, négligeable pour ce projet.
 */
@Component
public class ConvertisseurJetonCompte implements Converter<Jwt, AbstractAuthenticationToken> {

    private final CompteRepository comptes;

    public ConvertisseurJetonCompte(CompteRepository comptes) {
        this.comptes = comptes;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jeton) {
        Compte compte = idCompte(jeton.getSubject())
            .flatMap(comptes::findById)
            .orElseThrow(() -> new InvalidBearerTokenException("Le compte du jeton n'existe plus"));
        // Rôle normalisé : un compte saisi à la main (« prof ») a les mêmes droits que « PROF ».
        String role = compte.getRole().trim().toUpperCase(Locale.ROOT);
        return new JwtAuthenticationToken(jeton, List.of(new SimpleGrantedAuthority("ROLE_" + role)),
            jeton.getSubject());
    }

    private static Optional<Long> idCompte(String sub) {
        try {
            return Optional.of(Long.valueOf(sub));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
