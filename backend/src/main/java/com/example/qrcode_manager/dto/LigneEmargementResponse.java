package com.example.qrcode_manager.dto;

import java.time.OffsetDateTime;

/**
 * Une ligne de la feuille d'émargement (contrat : {@code LigneEmargement} dans models.ts).
 *
 * @param etudiant l'élève, désigné par l'id de son compte
 * @param statut {@code PRESENT} si une heure de présence est enregistrée, sinon {@code ABSENT} (non stocké)
 * @param scanneLe heure de présence : pointage du formateur
 * @param signeLe acte de signature ; null tant que l'élève n'a pas signé
 * @param signature tracé de la signature (attribut d d'un chemin SVG) ; null tant que l'élève n'a pas signé
 */
public record LigneEmargementResponse(
    Long id,
    IdentiteResponse etudiant,
    String statut,
    OffsetDateTime scanneLe,
    OffsetDateTime signeLe,
    String signature
) {}
