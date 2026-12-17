package com.example.qrcode_manager.dto;

import java.time.OffsetDateTime;

/**
 * Un cours et l'état de sa feuille (contrat : {@code Cours} dans models.ts).
 *
 * @param debut début, à l'heure de Paris avec son décalage (ex. 2026-12-15T09:00+01:00)
 * @param prof formateur, désigné par l'id de son compte
 * @param emargementOuvert feuille ouverte et pas encore validée : pointage et signature possibles
 * @param emargementOuvertLe première ouverture de la feuille ; null si elle n'a jamais été ouverte
 * @param signatureDemandeeLe envoi de la demande de signature aux présents ; null si pas encore envoyée
 * @param feuilleValideeLe validation de la feuille, qui ne change plus ensuite ; null si pas validée
 */
public record CoursResponse(
    Long id,
    String nomCours,
    OffsetDateTime debut,
    OffsetDateTime fin,
    PromotionResponse promotion,
    IdentiteResponse prof,
    SalleResponse salle,
    boolean emargementOuvert,
    OffsetDateTime emargementOuvertLe,
    OffsetDateTime signatureDemandeeLe,
    OffsetDateTime feuilleValideeLe
) {}
