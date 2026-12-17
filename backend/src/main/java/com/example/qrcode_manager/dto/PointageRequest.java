package com.example.qrcode_manager.dto;

/**
 * Pointage par le formateur (contrat : {@code PointageRequest}). Le statut reste une chaîne : une valeur
 * inconnue est refusée en 400 par EmargementService, avec un message qui liste les valeurs attendues.
 */
public record PointageRequest(String statut) {}
