package com.example.qrcode_manager.config;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/**
 * Compte connecté, tel que l'a établi ConvertisseurJetonCompte : l'id vient du jeton (claim sub), le rôle
 * de la base, relue à chaque requête. C'est la seule source d'identité des contrôleurs (ADR 0011) :
 * jamais un id passé dans l'URL ou le corps de la requête.
 */
public record CompteConnecte(Long id, String role) {
    public static final String PROF = "PROF";
    public static final String ETUDIANT = "ETUDIANT";
    public static final String ADMIN = "ADMIN";

    public static CompteConnecte de(Authentication authentification) {
        String role = authentification.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .filter(a -> a.startsWith("ROLE_"))
            .map(a -> a.substring("ROLE_".length()))
            .findFirst()
            .orElse("");
        return new CompteConnecte(Long.valueOf(authentification.getName()), role);
    }

    public boolean est(String autreRole) {
        return role.equals(autreRole);
    }
}
