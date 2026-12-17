package com.example.qrcode_manager.dto;

/**
 * Scan du QR code par le téléphone (contrat : {@code ScanQrRequest}). {@code Object} et non {@code String} :
 * Jackson convertirait un nombre en chaîne, alors que le contrat refuse en 400 tout ce qui n'en est pas une.
 */
public record ScanQrRequest(Object jeton) {}
