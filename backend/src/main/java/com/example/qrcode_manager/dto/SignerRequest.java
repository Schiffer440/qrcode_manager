package com.example.qrcode_manager.dto;

/**
 * Signature depuis l'application (contrat : {@code SignerRequest}). Le tracé est vérifié par
 * {@code TraceSignature} (400 s'il est vide, trop long ou hors grammaire).
 */
public record SignerRequest(String signature) {}
