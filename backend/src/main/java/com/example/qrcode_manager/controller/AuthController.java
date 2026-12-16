package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.dto.CompteConnecteResponse;
import com.example.qrcode_manager.dto.LoginRequest;
import com.example.qrcode_manager.dto.LoginResponse;
import com.example.qrcode_manager.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentification (contrat : docs/api.md, section « Authentification » ; ADR 0011).
 *
 * <ul>
 *   <li>POST /api/auth/login : public. 200 avec jeton et compte ; 401 identifiants invalides
 *       (même réponse pour un mail inconnu) ; 429 trop de tentatives.</li>
 *   <li>GET /api/auth/me : jeton requis (vérifié par Spring Security avant d'arriver ici). 401 sinon.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService service;

    public AuthController(AuthService service) {
        this.service = service;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest requete) {
        return service.connecter(requete);
    }

    /** L'identité vient du jeton ({@code sub}), jamais d'un paramètre de la requête. */
    @GetMapping("/me")
    public CompteConnecteResponse me(@AuthenticationPrincipal Jwt jeton) {
        return service.compteConnecte(jeton.getSubject());
    }
}
