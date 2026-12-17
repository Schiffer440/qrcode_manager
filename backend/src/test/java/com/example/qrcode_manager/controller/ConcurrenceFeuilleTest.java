package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.qrcode_manager.entity.Cours;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Prof;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.entity.Salle;
import com.example.qrcode_manager.repository.EmargementEleveRepository;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Écritures simultanées sur une même feuille : chacune verrouille la feuille, puis relit ce qu'elle modifie
 * (EmargementService.verrouillerEtRelire). Sans cela, une signature pourrait être effacée sans trace.
 *
 * <p>Comme {@link ConcurrenceCoursTest}, aucune transaction n'englobe le test ({@code NOT_SUPPORTED}) :
 * chaque requête a la sienne, comme en production, et tout ce que le test crée est supprimé après.
 * Un espion Mockito met une requête en pause au point critique, pendant qu'une autre passe.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ConcurrenceFeuilleTest extends AdministrationTestSupport {

    private static final String TRACE = "M10 20 L15 22";

    @MockitoSpyBean EmargementEleveRepository lignesRepository;

    private Prof prof;
    private Promotion promo;
    private Salle salleDuCours;
    private Eleve alice;
    private Cours coursSimultane;
    private String jetonProf;
    private ExecutorService executeur;

    @BeforeEach
    void preparer() throws Exception {
        prof = prof();
        promo = promotion();
        salleDuCours = salle();
        alice = eleve(promo);
        coursSimultane = cours(prof, promo, salleDuCours);
        jetonProf = jeton(prof.getCompte());
        executeur = Executors.newSingleThreadExecutor();

        // Feuille ouverte, Alice notée présente, demande de signature envoyée : elle peut signer.
        action("ouverture");
        mvc.perform(patch("/api/emargements/" + ligneAlice()).header("Authorization", jetonProf)
            .contentType(MediaType.APPLICATION_JSON).content("{\"statut\":\"PRESENT\"}")).andExpect(status().isOk());
        action("demande-signature");
    }

    @AfterEach
    void nettoyer() {
        executeur.shutdownNow();
        Long id = coursSimultane.getId();
        jdbc.update("delete from emargement_eleve where emargement_id in (select id from emargement where cours = ?)", id);
        jdbc.update("delete from emargement where cours = ?", id);
        jdbc.update("delete from cours where id = ?", id);
        jdbc.update("delete from eleve where id = ?", alice.getId());
        jdbc.update("delete from prof where id = ?", prof.getId());
        jdbc.update("delete from compte where id in (?, ?)", alice.getCompte().getId(), prof.getCompte().getId());
        jdbc.update("delete from promotion where id = ?", promo.getId());
        jdbc.update("delete from salle where id = ?", salleDuCours.getId());
    }

    private void action(String nom) throws Exception {
        mvc.perform(post("/api/cours/" + coursSimultane.getId() + "/" + nom).header("Authorization", jetonProf))
            .andExpect(status().isOk());
    }

    private Integer ligneAlice() throws Exception {
        return lire(mvc.perform(get("/api/cours/" + coursSimultane.getId() + "/emargements").header("Authorization", jetonProf))
            .andReturn(), "$[0].id");
    }

    private int signerAlice() throws Exception {
        return mvc.perform(post("/api/cours/" + coursSimultane.getId() + "/signature").header("Authorization", jeton(alice.getCompte()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"signature\":\"" + TRACE + "\"}"))
            .andReturn().getResponse().getStatus();
    }

    private Map<String, Object> ligneEnBase() {
        return jdbc.queryForMap("select heure, signe, signe_le, signature_path from emargement_eleve where eleve_id = ?", alice.getId());
    }

    /** Réponse par défaut de l'espion : délègue au vrai dépôt (un proxy d'interface n'a pas de « vraie méthode »). */
    private Answer<?> vraiDepot() {
        return Mockito.mockingDetails(lignesRepository).getMockCreationSettings().getDefaultAnswer();
    }

    /**
     * Le formateur repasse Alice absente au moment où elle signe : il a lu la ligne (pas encore signée), puis
     * Alice signe, puis il écrit. La ligne relue sous le verrou est signée : refus, la signature reste.
     * Sans relecture, Hibernate réécrirait la ligne lue avant la signature, et l'effacerait.
     */
    @Test
    void unPointageAbsentQuiCroiseUneSignatureNeLEffacePas() throws Exception {
        Integer ligne = ligneAlice();
        CountDownLatch ligneLue = new CountDownLatch(1);
        CountDownLatch signatureFaite = new CountDownLatch(1);
        Answer<?> vrai = vraiDepot();
        doAnswer(appel -> {
            Object resultat = vrai.answer(appel);
            ligneLue.countDown();
            assertThat(signatureFaite.await(10, TimeUnit.SECONDS)).isTrue();
            return resultat;
        }).when(lignesRepository).findWithCoursById(any());

        Future<Integer> pointage = executeur.submit(() -> mvc.perform(patch("/api/emargements/" + ligne)
                .header("Authorization", jetonProf).contentType(MediaType.APPLICATION_JSON).content("{\"statut\":\"ABSENT\"}"))
            .andReturn().getResponse().getStatus());
        assertThat(ligneLue.await(10, TimeUnit.SECONDS)).isTrue();
        int signature = signerAlice();
        signatureFaite.countDown();

        assertThat(signature).isEqualTo(200);
        assertThat(pointage.get(30, TimeUnit.SECONDS)).isEqualTo(409);
        Map<String, Object> enBase = ligneEnBase();
        assertThat(enBase.get("signature_path")).isEqualTo(TRACE);
        assertThat(enBase.get("signe_le")).isNotNull();
        assertThat(enBase.get("heure")).isNotNull();
    }

    /**
     * Alice signe pendant la validation : la signature attend la fin de la validation (verrou de la feuille),
     * puis est refusée sur la feuille validée. Alice, présente sans signature au moment de valider, est absente.
     * Sans verrou, la signature passerait (200) puis serait écrasée par la validation.
     */
    @Test
    void uneSignaturePendantLaValidationAttendPuisEstRefusee() throws Exception {
        CountDownLatch lignesLues = new CountDownLatch(1);
        Answer<?> vrai = vraiDepot();
        doAnswer(appel -> {
            Object resultat = vrai.answer(appel);
            lignesLues.countDown();
            Thread.sleep(1_000);
            return resultat;
        }).when(lignesRepository).findByEmargement_Id(any());

        Future<Integer> validation = executeur.submit(() -> mvc.perform(post("/api/cours/" + coursSimultane.getId() + "/validation")
                .header("Authorization", jetonProf)).andReturn().getResponse().getStatus());
        assertThat(lignesLues.await(10, TimeUnit.SECONDS)).isTrue();
        int signature = signerAlice();

        assertThat(validation.get(30, TimeUnit.SECONDS)).isEqualTo(200);
        assertThat(signature).isEqualTo(409);
        Map<String, Object> enBase = ligneEnBase();
        assertThat(enBase.get("heure")).isNull();
        assertThat(enBase.get("signe_le")).isNull();
        assertThat(enBase.get("signature_path")).isNull();
        assertThat((List<?>) jdbc.queryForList("select 1 from emargement where cours = ? and validee_le is not null",
            coursSimultane.getId())).hasSize(1);
    }
}
