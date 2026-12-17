package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.config.CompteConnecte;
import com.example.qrcode_manager.dto.DemandeSignatureResponse;
import com.example.qrcode_manager.dto.QrSignatureResponse;
import com.example.qrcode_manager.dto.ScanQrRequest;
import com.example.qrcode_manager.dto.ScanQrResponse;
import com.example.qrcode_manager.dto.VerificationPasseRequest;
import com.example.qrcode_manager.service.QrSignatureService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * QR code de la fenêtre de signature (ADR 0016). Rôles dans SecurityConfig : ETUDIANT pour le jeton et la
 * vérification, public pour le scan. L'élève est toujours celui du jeton de connexion.
 */
@RestController
public class QrSignatureController {
    private final QrSignatureService service;

    public QrSignatureController(QrSignatureService service) { this.service = service; }

    /** Jeton à afficher dans le QR code ; le front en redemande un toutes les 10 s. */
    @GetMapping("/api/cours/{id}/qr-signature")
    public QrSignatureResponse jeton(@PathVariable Long id, Authentication authentification) {
        return service.jeton(id, CompteConnecte.de(authentification).id());
    }

    /** Scan par le téléphone, connecté ou non : échange le jeton contre un laissez-passer de 5 min. */
    @PostMapping("/api/qr-signature/scan")
    public ScanQrResponse scanner(@RequestBody ScanQrRequest request) {
        return service.scanner(request.jeton());
    }

    /** Après connexion : le laissez-passer est-il celui de l'élève, et sa signature est-elle toujours attendue ? */
    @PostMapping("/api/cours/{id}/qr-signature/verification")
    public DemandeSignatureResponse verifier(@PathVariable Long id, @RequestBody VerificationPasseRequest request,
                                             Authentication authentification) {
        return service.verifier(id, request.passe(), CompteConnecte.de(authentification).id());
    }
}
