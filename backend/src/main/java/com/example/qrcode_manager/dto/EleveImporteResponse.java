package com.example.qrcode_manager.dto;

/**
 * Élève créé par import CSV (contrat : {@code EleveImporte}).
 *
 * <p>Le mot de passe provisoire, généré par le serveur, n'est renvoyé qu'ici et une seule fois :
 * il n'est stocké que haché. L'administration le transmet à l'élève.
 */
public record EleveImporteResponse(Long id, String nom, String prenom, String mail, PromotionResponse promotion,
                                   String motDePasseProvisoire) {}
