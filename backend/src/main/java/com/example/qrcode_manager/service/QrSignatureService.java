package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.DemandeSignatureResponse;
import com.example.qrcode_manager.dto.QrSignatureResponse;
import com.example.qrcode_manager.dto.ScanQrResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * QR code de la fenêtre de signature (ADR 0016) : il invite l'élève à signer sur son téléphone plutôt qu'à
 * la souris. Ce n'est pas une preuve de présence : la présence est notée par le formateur (ADR 0009), et la
 * signature passe toujours par {@link EmargementService#signer}, avec tous ses contrôles.
 *
 * <p>Déroulé : l'ordinateur affiche un jeton qui change toutes les 10 s ; le téléphone qui le scanne
 * l'échange contre un laissez-passer de 5 min (route publique : on n'est pas forcément déjà connecté sur
 * le téléphone) ; une fois l'élève connecté, la page de signature vérifie que le laissez-passer est bien
 * le sien et que sa signature est toujours attendue.
 */
@Service
public class QrSignatureService {
    private final JetonsQrSignature jetons;
    private final EmargementService emargementService;

    public QrSignatureService(JetonsQrSignature jetons, EmargementService emargementService) {
        this.jetons = jetons;
        this.emargementService = emargementService;
    }

    /**
     * Jeton du QR code pour l'élève connecté. 409 si aucune signature n'est attendue de lui pour ce cours
     * (cours inexistant, autre promo, pas noté présent, pas de demande, feuille fermée ou validée, déjà
     * signé) : la même réponse dans tous les cas, rien n'est révélé.
     */
    public QrSignatureResponse jeton(Long coursId, Long compteId) {
        if (emargementService.demandeDeSignature(coursId, compteId).isEmpty()) {
            throw aucuneSignatureAttendue();
        }
        JetonsQrSignature.Jeton jeton = jetons.jeton(coursId, compteId);
        return new QrSignatureResponse(jeton.valeur(), jeton.expireLe());
    }

    /** Scan par le téléphone, sans connexion : 400 si le jeton n'est pas une chaîne, 410 s'il est expiré ou invalide. */
    public ScanQrResponse scanner(Object jeton) {
        if (!(jeton instanceof String valeur)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Jeton de QR code attendu.");
        }
        JetonsQrSignature.Passe passe = jetons.echanger(valeur).orElseThrow(() -> expire(
            "Ce QR code a expiré : scannez celui affiché en ce moment sur votre ordinateur."));
        return new ScanQrResponse(passe.coursId(), passe.valeur(), passe.expireLe());
    }

    /**
     * Après connexion sur le téléphone : 400 si le laissez-passer n'est pas une chaîne ; 410 s'il est invalide,
     * expiré, ou délivré pour un autre cours ou un autre élève ; 409 si la signature n'est plus attendue.
     */
    public DemandeSignatureResponse verifier(Long coursId, Object passe, Long compteId) {
        if (!(passe instanceof String valeur)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Laissez-passer attendu.");
        }
        jetons.lirePasse(valeur)
            .filter(p -> p.coursId() == coursId && p.compteId() == compteId)
            .orElseThrow(() -> expire(
                "Ce lien de signature n'est plus valable : scannez à nouveau le QR code affiché sur votre ordinateur."));
        return emargementService.demandeDeSignature(coursId, compteId).orElseThrow(QrSignatureService::aucuneSignatureAttendue);
    }

    private static ResponseStatusException aucuneSignatureAttendue() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Aucune signature n'est attendue de vous pour ce cours.");
    }

    private static ResponseStatusException expire(String detail) {
        return new ResponseStatusException(HttpStatus.GONE, detail);
    }
}
