package com.example.qrcode_manager.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.ErrorResponseException;

/** Limite de tentatives de connexion, avec une horloge qu'on fait avancer à la main. */
class LimiteurTentativesConnexionTest {

    private static final String MAIL = "alice@ecole.fr";

    /** Horloge réglable : seule façon de tester la fenêtre de 15 minutes sans attendre. */
    private static final class HorlogeReglable extends Clock {
        private Instant maintenant = Instant.parse("2026-12-15T08:00:00Z");

        void avancer(Duration duree) {
            maintenant = maintenant.plus(duree);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return maintenant; }
    }

    private HorlogeReglable horloge;
    private LimiteurTentativesConnexion limiteur;

    @BeforeEach
    void preparer() {
        horloge = new HorlogeReglable();
        limiteur = new LimiteurTentativesConnexion(horloge);
    }

    private void echouer(int fois) {
        for (int i = 0; i < fois; i++) {
            limiteur.echec(MAIL);
        }
    }

    private void assertBloque() {
        assertThatThrownBy(() -> limiteur.verifier(MAIL))
            .isInstanceOfSatisfying(ErrorResponseException.class,
                e -> org.assertj.core.api.Assertions.assertThat(e.getStatusCode().value()).isEqualTo(429));
    }

    @Test
    void laisseEssayerJusquaCinqEchecs() {
        echouer(LimiteurTentativesConnexion.MAX_ECHECS - 1);

        assertThatCode(() -> limiteur.verifier(MAIL)).doesNotThrowAnyException();
    }

    @Test
    void bloqueApresCinqEchecs() {
        echouer(LimiteurTentativesConnexion.MAX_ECHECS);

        assertBloque();
    }

    @Test
    void resteBloqueJusquaLaFinDeLaFenetre() {
        echouer(LimiteurTentativesConnexion.MAX_ECHECS);
        horloge.avancer(LimiteurTentativesConnexion.FENETRE.minusSeconds(1));

        assertBloque();
    }

    @Test
    void debloqueApresQuinzeMinutes() {
        echouer(LimiteurTentativesConnexion.MAX_ECHECS);
        horloge.avancer(LimiteurTentativesConnexion.FENETRE);

        assertThatCode(() -> limiteur.verifier(MAIL)).doesNotThrowAnyException();
    }

    @Test
    void uneNouvelleFenetreRepartDeZero() {
        echouer(LimiteurTentativesConnexion.MAX_ECHECS);
        horloge.avancer(LimiteurTentativesConnexion.FENETRE);
        echouer(LimiteurTentativesConnexion.MAX_ECHECS - 1);

        assertThatCode(() -> limiteur.verifier(MAIL)).doesNotThrowAnyException();
    }

    @Test
    void uneConnexionReussieRemetLeCompteurAZero() {
        echouer(LimiteurTentativesConnexion.MAX_ECHECS - 1);
        limiteur.succes(MAIL);
        echouer(LimiteurTentativesConnexion.MAX_ECHECS - 1);

        assertThatCode(() -> limiteur.verifier(MAIL)).doesNotThrowAnyException();
    }

    @Test
    void lesEchecsDUnMailNeBloquentPasUnAutre() {
        echouer(LimiteurTentativesConnexion.MAX_ECHECS);

        assertThatCode(() -> limiteur.verifier("bob@ecole.fr")).doesNotThrowAnyException();
    }
}
