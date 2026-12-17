package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.config.CompteConnecte;
import com.example.qrcode_manager.dto.DemandeSignatureResponse;
import com.example.qrcode_manager.dto.EmargementEtudiantResponse;
import com.example.qrcode_manager.service.EmargementService;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Espace de l'élève connecté (rôle ETUDIANT, SecurityConfig). L'élève est toujours celui du jeton. */
@RestController
@RequestMapping("/api/me")
public class EspaceEtudiantController {
    private final EmargementService service;

    public EspaceEtudiantController(EmargementService service) { this.service = service; }

    /** Signatures attendues ; interrogée toutes les 5 s par l'accueil de l'élève. */
    @GetMapping("/demandes-signature")
    public List<DemandeSignatureResponse> demandesDeSignature(Authentication authentification) {
        return service.demandesDeSignature(CompteConnecte.de(authentification).id());
    }

    /** Historique de ses émargements. */
    @GetMapping("/emargements")
    public List<EmargementEtudiantResponse> historique(Authentication authentification) {
        return service.historique(CompteConnecte.de(authentification).id());
    }
}
