package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Prof;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.entity.Salle;
import com.example.qrcode_manager.repository.CoursRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Concurrence promise par l'ADR 0013 : deux plannings simultanés dans la même salle ne passent pas tous les deux.
 *
 * <p>Comme {@link AtomiciteAdministrationTest}, aucune transaction n'englobe le test ({@code NOT_SUPPORTED}) :
 * chaque requête a la sienne, comme en production, et ce que le test crée est supprimé après.
 * La recherche des chevauchements est ralentie (espion Mockito) pour que les deux requêtes la fassent
 * en même temps si rien ne les sépare : sans le verrou de la salle, les deux cours seraient créés.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ConcurrenceCoursTest extends AdministrationTestSupport {

    @MockitoSpyBean CoursRepository coursRepository;

    private final List<Long> salles = new ArrayList<>();
    private final List<Long> promos = new ArrayList<>();
    private final List<Long> comptes = new ArrayList<>();

    @AfterEach
    void nettoyer() {
        for (Long id : salles) {
            jdbc.update("delete from cours where salle = ?", id);
            jdbc.update("delete from salle where id = ?", id);
        }
        for (Long id : comptes) {
            jdbc.update("delete from prof where compte = ?", id);
            jdbc.update("delete from compte where id = ?", id);
        }
        for (Long id : promos) {
            jdbc.update("delete from promotion where id = ?", id);
        }
    }

    private Prof profSuivi() {
        Prof prof = prof();
        comptes.add(prof.getCompte().getId());
        return prof;
    }

    private Promotion promoSuivie() {
        Promotion promo = promotion();
        promos.add(promo.getId());
        return promo;
    }

    @Test
    void deuxPlanningsSimultanesDansLaMemeSalleNePassentPasTousLesDeux() throws Exception {
        Salle salle = salle();
        salles.add(salle.getId());
        Compte admin = compte("ADMIN");
        comptes.add(admin.getId());
        String jeton = jeton(admin);
        // Deux formateurs et deux promos différents : seule la salle est disputée.
        String corps1 = corps(salle, promoSuivie(), profSuivi(), "09:00", "11:00");
        String corps2 = corps(salle, promoSuivie(), profSuivi(), "10:00", "12:00");

        // Le dépôt est un proxy d'interface : pas de « vraie méthode » à appeler. La réponse par défaut de
        // l'espion, elle, délègue au vrai dépôt.
        Answer<?> vraiDepot = Mockito.mockingDetails(coursRepository).getMockCreationSettings().getDefaultAnswer();
        doAnswer(appel -> {
            Object resultat = vraiDepot.answer(appel);
            Thread.sleep(500);
            return resultat;
        }).when(coursRepository).chevauchements(any(), any(), any(), any(), any(), any(), any());

        CountDownLatch depart = new CountDownLatch(1);
        ExecutorService executeur = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> statuts = new ArrayList<>();
            for (String corps : List.of(corps1, corps2)) {
                Callable<Integer> requete = () -> {
                    depart.await();
                    return mvc.perform(post("/api/cours").header("Authorization", jeton)
                            .contentType(MediaType.APPLICATION_JSON).content(corps))
                        .andReturn().getResponse().getStatus();
                };
                statuts.add(executeur.submit(requete));
            }
            depart.countDown();

            List<Integer> obtenus = new ArrayList<>();
            for (Future<Integer> statut : statuts) {
                obtenus.add(statut.get(30, TimeUnit.SECONDS));
            }
            assertThat(obtenus).containsExactlyInAnyOrder(201, 409);
        } finally {
            executeur.shutdownNow();
        }
        assertThat(jdbc.queryForObject("select count(*) from cours where salle = ?", Integer.class, salle.getId())).isEqualTo(1);
    }

    private static String corps(Salle salle, Promotion promo, Prof prof, String debut, String fin) {
        return "{\"nomCours\":\"Cours simultané\",\"debut\":\"2026-12-15T" + debut + ":00+01:00\",\"fin\":\"2026-12-15T"
            + fin + ":00+01:00\",\"promotionId\":" + promo.getId() + ",\"salleId\":" + salle.getId()
            + ",\"profId\":" + prof.getCompte().getId() + "}";
    }
}
