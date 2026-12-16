package com.example.qrcode_manager.testing;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Horloge de test qu'on règle et qu'on fait avancer à la main : seule façon de tester une
 * expiration (jeton de 8 h, fenêtre de 15 min) sans attendre ni dépendre de l'heure réelle.
 * Thread-safe : lue par plusieurs requêtes à la fois dans les tests d'intégration.
 */
public final class HorlogeReglable extends Clock {

    /** Instant de départ, à la seconde pile (les dates d'un JWT sont en secondes). */
    public static final Instant DEPART = Instant.parse("2026-12-15T08:00:00Z");

    private volatile Instant maintenant = DEPART;

    public void regler(Instant instant) {
        maintenant = instant;
    }

    public void avancer(Duration duree) {
        maintenant = maintenant.plus(duree);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return maintenant;
    }
}
