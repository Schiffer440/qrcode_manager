package com.example.qrcode_manager.service;

import static com.example.qrcode_manager.service.LimiteurTentativesConnexion.FENETRE;
import static com.example.qrcode_manager.service.LimiteurTentativesConnexion.MAX_TENTATIVES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.qrcode_manager.testing.HorlogeReglable;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.ErrorResponseException;

/** Limite de tentatives de connexion, avec une horloge qu'on fait avancer à la main. */
class LimiteurTentativesConnexionTest {

    private static final String CLE = "compte:1";

    private HorlogeReglable horloge;
    private LimiteurTentativesConnexion limiteur;

    @BeforeEach
    void preparer() {
        horloge = new HorlogeReglable();
        limiteur = new LimiteurTentativesConnexion(horloge);
    }

    private void tenter(int fois) {
        for (int i = 0; i < fois; i++) {
            limiteur.tenter(CLE);
        }
    }

    private void assertBloque() {
        assertThatThrownBy(() -> limiteur.tenter(CLE))
            .isInstanceOfSatisfying(ErrorResponseException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(429));
    }

    private void assertAutorise() {
        assertThatCode(() -> limiteur.tenter(CLE)).doesNotThrowAnyException();
    }

    @Test
    void autoriseLesCinqPremieresTentatives() {
        tenter(MAX_TENTATIVES - 1);

        assertAutorise(); // la 5e
    }

    @Test
    void refuseLaSixiemeTentative() {
        tenter(MAX_TENTATIVES);

        assertBloque();
    }

    @Test
    void resteBloqueJusquaLaFinDeLaFenetre() {
        tenter(MAX_TENTATIVES);
        horloge.avancer(FENETRE.minusSeconds(1));

        assertBloque();
    }

    @Test
    void debloqueQuandLaFenetreEstEcoulee() {
        tenter(MAX_TENTATIVES);
        horloge.avancer(FENETRE);

        assertAutorise();
    }

    /** Sans remise à zéro de l'heure de début, le limiteur ne bloquerait plus jamais ce compte. */
    @Test
    void bloqueDeNouveauDansUneNouvelleFenetre() {
        tenter(MAX_TENTATIVES);
        horloge.avancer(FENETRE);
        tenter(MAX_TENTATIVES);

        assertBloque();
    }

    @Test
    void uneConnexionReussieRemetLeCompteurAZero() {
        tenter(MAX_TENTATIVES);
        limiteur.succes(CLE);
        tenter(MAX_TENTATIVES - 1);

        assertAutorise();
    }

    @Test
    void lesTentativesDUnCompteNeBloquentPasUnAutre() {
        tenter(MAX_TENTATIVES);

        assertThatCode(() -> limiteur.tenter("compte:2")).doesNotThrowAnyException();
    }

    /**
     * Relecture de sécurité : des tentatives envoyées en même temps ne doivent pas passer toutes
     * pendant que BCrypt calcule. Sur 30 tentatives simultanées, exactement 5 sont autorisées.
     *
     * <p>Une erreur de concurrence ne se produit qu'au hasard : le scénario est rejoué 200 fois, avec
     * un limiteur neuf à chaque fois. Un seul tour mauvais fait échouer le test. (Mesuré : un compteur
     * non atomique n'était détecté qu'une fois sur trois avec un seul tour.)
     */
    @Test
    void desTentativesSimultaneesNeDepassentPasLeMaximum() throws Exception {
        int simultanees = 30;
        ExecutorService executeur = Executors.newFixedThreadPool(simultanees);
        try {
            for (int tour = 0; tour < 200; tour++) {
                LimiteurTentativesConnexion neuf = new LimiteurTentativesConnexion(horloge);
                CountDownLatch depart = new CountDownLatch(1);
                List<Future<Boolean>> resultats = new ArrayList<>();
                for (int i = 0; i < simultanees; i++) {
                    resultats.add(executeur.submit(() -> {
                        depart.await();
                        try {
                            neuf.tenter(CLE);
                            return true;
                        } catch (ErrorResponseException e) {
                            return false;
                        }
                    }));
                }
                depart.countDown();
                int autorisees = 0;
                for (Future<Boolean> resultat : resultats) {
                    if (resultat.get(10, TimeUnit.SECONDS)) {
                        autorisees++;
                    }
                }
                assertThat(autorisees).as("tour %d", tour).isEqualTo(MAX_TENTATIVES);
            }
        } finally {
            executeur.shutdownNow();
        }
    }
}
