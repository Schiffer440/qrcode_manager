package com.example.qrcode_manager.dto;

import java.time.Instant;

/**
 * Jeton à afficher dans le QR code de la fenêtre de signature (contrat : {@code QrSignature}).
 * Le front en redemande un à chaque fenêtre de 10 s.
 */
public record QrSignatureResponse(String jeton, Instant expireLe) {}
