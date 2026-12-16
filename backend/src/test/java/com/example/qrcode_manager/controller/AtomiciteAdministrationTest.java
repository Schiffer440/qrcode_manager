package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.repository.CompteRepository;
import com.example.qrcode_manager.repository.ProfRepository;
import com.example.qrcode_manager.service.CompteService;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Atomicité promise par l'ADR 0012 : compte et fiche créés ensemble, import tout ou rien.
 *
 * <p>Contrairement aux autres tests de l'administration, aucune transaction n'englobe le test
 * ({@code NOT_SUPPORTED}) : sinon les services la rejoindraient, et retirer leur {@code @Transactional}
 * ne ferait échouer aucun test. Ce que le test crée est donc vraiment écrit, puis supprimé après.
 * Une panne est provoquée au milieu de l'opération (espion Mockito) pour vérifier que rien n'en reste.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AtomiciteAdministrationTest extends AdministrationTestSupport {

    @MockitoSpyBean CompteService compteService;
    @MockitoSpyBean ProfRepository profRepository;
    @MockitoSpyBean CompteRepository compteRepository;

    private final List<String> mails = new ArrayList<>();
    private final List<Long> promosCreees = new ArrayList<>();
    private final List<Long> comptesCrees = new ArrayList<>();

    @AfterEach
    void nettoyer() {
        for (String mail : mails) {
            jdbc.update("delete from eleve where compte in (select id from compte where lower(mail) = lower(?))", mail);
            jdbc.update("delete from prof where compte in (select id from compte where lower(mail) = lower(?))", mail);
            jdbc.update("delete from compte where lower(mail) = lower(?)", mail);
        }
        for (Long id : comptesCrees) {
            jdbc.update("delete from compte where id = ?", id);
        }
        for (Long id : promosCreees) {
            jdbc.update("delete from eleve where promotion = ?", id);
            jdbc.update("delete from promotion where id = ?", id);
        }
    }

    private String nouveauMail() {
        String mail = mailUnique();
        mails.add(mail);
        return mail;
    }

    private String jetonAdminSuivi() {
        Compte admin = compte("ADMIN");
        comptesCrees.add(admin.getId());
        return jeton(admin);
    }

    @Test
    void unImportQuiEchoueEnCoursDeRouteNeLaisseAucunEleve() throws Exception {
        Promotion promo = promotion();
        promosCreees.add(promo.getId());
        String premier = nouveauMail();
        String second = nouveauMail();
        // Le premier compte est vraiment créé, le second échoue comme si la base l'avait refusé.
        AtomicInteger appels = new AtomicInteger();
        doAnswer(invocation -> {
            if (appels.incrementAndGet() == 2) {
                throw new DataIntegrityViolationException("panne simulée");
            }
            return invocation.callRealMethod();
        }).when(compteService).creer(anyString(), anyString(), anyString(), anyString(), anyString());

        mvc.perform(multipart("/api/eleves/import")
                .file(new MockMultipartFile("fichier", "eleves.csv", "text/csv",
                    ("nom;prenom;mail\nUn;Premier;" + premier + "\nDeux;Second;" + second).getBytes(StandardCharsets.UTF_8)))
                .param("promotionId", String.valueOf(promo.getId()))
                .header("Authorization", jetonAdminSuivi()))
            .andExpect(status().isConflict());

        assertThat(comptes.findByMailIgnoreCase(premier)).as("premier élève annulé avec le reste").isEmpty();
        assertThat(eleves.countByPromotion_Id(promo.getId())).isZero();
    }

    @Test
    void unFormateurDontLaFicheNePeutEtreCreeeNeLaissePasDeCompte() throws Exception {
        String mail = nouveauMail();
        doThrow(new DataIntegrityViolationException("panne simulée")).when(profRepository).save(any());

        mvc.perform(post("/api/profs").header("Authorization", jetonAdminSuivi()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Martin\",\"prenom\":\"Léa\",\"mail\":\"" + mail + "\",\"motDePasse\":\"" + MOT_DE_PASSE + "\"}"))
            .andExpect(status().isConflict());

        assertThat(comptes.findByMailIgnoreCase(mail)).as("compte annulé avec la fiche").isEmpty();
    }

    /**
     * Deux créations simultanées avec le même mail : la vérification du service passe pour les deux,
     * c'est l'index unique de la base qui refuse la seconde. La réponse est un 409 sans aucun détail
     * du schéma (nom d'index, message PostgreSQL).
     */
    @Test
    void unDoublonDetecteParLaBaseRenvoie409SansDetailDuSchema() throws Exception {
        String mail = nouveauMail();
        Compte existant = compte("ETUDIANT");
        comptesCrees.add(existant.getId());
        jdbc.update("update compte set mail = ? where id = ?", mail, existant.getId());
        String admin = jetonAdminSuivi();
        doReturn(false).when(compteRepository).existsByMailIgnoreCase(anyString());

        String corps = mvc.perform(post("/api/profs").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Martin\",\"prenom\":\"Léa\",\"mail\":\"" + mail.toUpperCase() + "\",\"motDePasse\":\"" + MOT_DE_PASSE + "\"}"))
            .andExpect(status().isConflict())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(jsonPath("$.title").value("Conflit"))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(corps).doesNotContainIgnoringCase("compte_mail").doesNotContainIgnoringCase("duplicate")
            .doesNotContainIgnoringCase("constraint").doesNotContain("SQL");
    }
}
