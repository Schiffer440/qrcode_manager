package com.example.qrcode_manager.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.qrcode_manager.testing.HorlogeReglable;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Jetons du QR code de signature (ADR 0016) : fenêtres de 10 s, laissez-passer de 5 min, authenticité. */
class JetonsQrSignatureTest {

    private static final SecretKey CLE = cle("une-cle-de-test-de-plus-de-32-octets-pour-hs256");

    private HorlogeReglable horloge;
    private JetonsQrSignature jetons;

    @BeforeEach
    void preparer() {
        horloge = new HorlogeReglable();
        jetons = new JetonsQrSignature(CLE, horloge);
    }

    private static SecretKey cle(String secret) {
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Test
    void leJetonChangeToutesLesDixSecondesEtExpireEnFinDeFenetre() {
        horloge.regler(Instant.parse("2026-12-15T08:00:03Z"));
        JetonsQrSignature.Jeton premier = jetons.jeton(7, 42);
        assertThat(premier.expireLe()).isEqualTo(Instant.parse("2026-12-15T08:00:10Z"));

        horloge.regler(Instant.parse("2026-12-15T08:00:09.999Z"));
        assertThat(jetons.jeton(7, 42).valeur()).isEqualTo(premier.valeur());

        horloge.regler(Instant.parse("2026-12-15T08:00:10Z"));
        assertThat(jetons.jeton(7, 42).valeur()).isNotEqualTo(premier.valeur());
    }

    @Test
    void leJetonDeLaFenetrePrecedenteEstAccepteMaisPasCeluiDAvant() {
        String jeton = jetons.jeton(7, 42).valeur();

        horloge.avancer(Duration.ofSeconds(10));
        assertThat(jetons.echanger(jeton)).isPresent();

        horloge.avancer(Duration.ofSeconds(10));
        assertThat(jetons.echanger(jeton)).isEmpty();
    }

    @Test
    void unJetonDuFuturEstRefuse() {
        horloge.avancer(Duration.ofSeconds(10));
        String jetonDuFutur = jetons.jeton(7, 42).valeur();
        horloge.avancer(Duration.ofSeconds(-10));

        assertThat(jetons.echanger(jetonDuFutur)).isEmpty();
    }

    @Test
    void leScanDonneUnLaissezPasserDeCinqMinutesPourLeMemeCoursEtLeMemeEleve() {
        JetonsQrSignature.Passe passe = jetons.echanger(jetons.jeton(7, 42).valeur()).orElseThrow();
        assertThat(passe.coursId()).isEqualTo(7);
        assertThat(passe.compteId()).isEqualTo(42);
        assertThat(passe.expireLe()).isEqualTo(HorlogeReglable.DEPART.plus(Duration.ofMinutes(5)));

        horloge.avancer(Duration.ofMinutes(5).minusSeconds(1));
        assertThat(jetons.lirePasse(passe.valeur())).isPresent();

        horloge.avancer(Duration.ofSeconds(1));
        assertThat(jetons.lirePasse(passe.valeur())).isEmpty();
    }

    @Test
    void unJetonDeQrNeSertPasDeLaissezPasserNiLInverse() {
        // Même structure (trois nombres et un MAC) : seul le type mêlé au MAC les distingue.
        String jeton = jetons.jeton(7, 42).valeur();
        String passe = jetons.echanger(jeton).orElseThrow().valeur();

        assertThat(jetons.lirePasse(jeton)).isEmpty();
        assertThat(jetons.echanger(passe)).isEmpty();
    }

    @Test
    void unJetonModifieOuSigneAvecUneAutreCleEstRefuse() {
        String jeton = jetons.jeton(7, 42).valeur();
        // Autre élève, même MAC.
        assertThat(jetons.echanger(jeton.replaceFirst("^7\\.42\\.", "7.43."))).isEmpty();

        JetonsQrSignature autreServeur = new JetonsQrSignature(cle("une-autre-cle-de-plus-de-32-octets-pour-hs256"), horloge);
        assertThat(jetons.echanger(autreServeur.jeton(7, 42).valeur())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "qr-7-1", "7.42.1", "-7.42.1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
        "7.42.1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "7.42.1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA\n" })
    void unJetonMalFormeEstRefuse(String jeton) {
        assertThat(jetons.echanger(jeton)).isEmpty();
        assertThat(jetons.lirePasse(jeton)).isEmpty();
    }

    @Test
    void unJetonTropLongOuAbsentEstRefuseSansEtreAnalyse() {
        assertThat(jetons.echanger("1".repeat(10_000))).isEmpty();
        assertThat(jetons.echanger(null)).isEmpty();
        assertThat(jetons.lirePasse(null)).isEmpty();
    }

    @Test
    void laCleDesQrNEstPasCelleDesJwt() {
        assertThat(JetonsQrSignature.deriver(CLE).getEncoded()).isNotEqualTo(CLE.getEncoded());
    }
}
