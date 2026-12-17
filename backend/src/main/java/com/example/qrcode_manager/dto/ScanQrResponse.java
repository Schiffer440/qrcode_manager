package com.example.qrcode_manager.dto;

import java.time.Instant;

/** Laissez-passer remis au téléphone après un scan valable (contrat : {@code ScanQrResponse}). */
public record ScanQrResponse(Long coursId, String passe, Instant expireLe) {}
