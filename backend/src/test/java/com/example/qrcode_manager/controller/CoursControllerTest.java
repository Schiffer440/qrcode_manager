package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Cours;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Prof;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.entity.Salle;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Cours et feuilles d'émargement : nom du cours (V3) et droits tirés du jeton (ADR 0011).
 * Un formateur ne voit et ne modifie que ses cours, un étudiant ne voit que ceux de sa promo et ne
 * signe que pour lui-même. La forme de la réponse n'est pas encore celle du contrat (lot 4).
 */
class CoursControllerTest extends AdministrationTestSupport {

    private static String corps(String nomCoursJson, Promotion promo, Salle salle, String complement) {
        return "{\"nomCours\":" + nomCoursJson + ",\"heureDebut\":\"09:00\",\"heureFin\":\"12:00\",\"jour\":\"2026-12-16\","
            + "\"promotionId\":" + promo.getId() + ",\"salleId\":" + salle.getId() + complement + "}";
    }

    private ResultActions creerPar(Prof prof, String corps) throws Exception {
        return mvc.perform(post("/api/cours").header("Authorization", jeton(prof.getCompte()))
            .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private ResultActions creer(String nomCoursJson) throws Exception {
        return creerPar(prof(), corps(nomCoursJson, promotion(), salle(), ""));
    }

    // ---------------------------------------------------------------- nom du cours (V3)

    @Test
    void enregistreEtRenvoieLeNomDuCours() throws Exception {
        MvcResult resultat = creer("\"  Architecture logicielle \"")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.nomCours").value("Architecture logicielle"))
            .andReturn();

        Integer id = lire(resultat, "$.id");
        relireDepuisLaBase();
        assertThat(cours.findById(id.longValue())).get()
            .extracting(Cours::getNomCours).isEqualTo("Architecture logicielle");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"   \""})
    void refuseUnCoursSansNom(String nomCours) throws Exception {
        creer(nomCours)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.nomCours").isNotEmpty());
    }

    @Test
    void refuseUnNomDePlusDe200Caracteres() throws Exception {
        creer("\"" + "x".repeat(201) + "\"").andExpect(status().isBadRequest());
    }

    @Test
    void refuseUnePromoOuUneSalleInconnuesEn400() throws Exception {
        Promotion inconnue = new Promotion();
        inconnue.setId(Long.MAX_VALUE);
        creerPar(prof(), corps("\"Cours\"", inconnue, salle(), ""))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Promotion inconnue."));
    }

    // ---------------------------------------------------------------- droits du formateur

    /** Le formateur est celui du jeton : un profId glissé dans le corps est ignoré. */
    @Test
    void unFormateurCreeToujoursSesPropresCours() throws Exception {
        Prof moi = prof();
        Prof autre = prof();

        MvcResult resultat = creerPar(moi, corps("\"Cours\"", promotion(), salle(), ",\"profId\":" + autre.getId()))
            .andExpect(status().isCreated())
            .andReturn();

        Integer id = lire(resultat, "$.id");
        relireDepuisLaBase();
        assertThat(cours.findById(id.longValue())).get()
            .extracting(c -> c.getProf().getId()).isEqualTo(moi.getId());
    }

    @Test
    void unCompteFormateurSansFicheNePeutPasCreerDeCours() throws Exception {
        Compte sansFiche = compte("PROF");

        mvc.perform(post("/api/cours").header("Authorization", jeton(sansFiche)).contentType(MediaType.APPLICATION_JSON)
                .content(corps("\"Cours\"", promotion(), salle(), "")))
            .andExpect(status().isForbidden());
    }

    @Test
    void neLitNiNeModifieNiNeSupprimeLeCoursDUnAutreFormateur() throws Exception {
        Cours sienAutre = cours(prof(), promotion(), salle());
        Prof moi = prof();
        String jeton = jeton(moi.getCompte());

        mvc.perform(get("/api/cours/" + sienAutre.getId()).header("Authorization", jeton))
            .andExpect(status().isForbidden());
        mvc.perform(put("/api/cours/" + sienAutre.getId()).header("Authorization", jeton)
                .contentType(MediaType.APPLICATION_JSON).content(corps("\"Piraté\"", promotion(), salle(), "")))
            .andExpect(status().isForbidden());
        mvc.perform(delete("/api/cours/" + sienAutre.getId()).header("Authorization", jeton))
            .andExpect(status().isForbidden());

        relireDepuisLaBase();
        assertThat(cours.findById(sienAutre.getId())).get().extracting(Cours::getNomCours).isEqualTo("Cours de test");
    }

    @Test
    void modifieEtSupprimeSonPropreCours() throws Exception {
        Prof moi = prof();
        Cours sien = cours(moi, promotion(), salle());
        String jeton = jeton(moi.getCompte());

        mvc.perform(put("/api/cours/" + sien.getId()).header("Authorization", jeton)
                .contentType(MediaType.APPLICATION_JSON).content(corps("\"Renommé\"", promotion(), salle(), "")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nomCours").value("Renommé"));
        mvc.perform(delete("/api/cours/" + sien.getId()).header("Authorization", jeton))
            .andExpect(status().isNoContent());
    }

    @Test
    void laListeNeContientQueLesCoursDuFormateurEtSeFiltreParJour() throws Exception {
        Prof moi = prof();
        Cours sien = cours(moi, promotion(), salle());
        Cours autre = cours(prof(), promotion(), salle());
        String jeton = jeton(moi.getCompte());

        MvcResult tous = mvc.perform(get("/api/cours").header("Authorization", jeton)).andExpect(status().isOk()).andReturn();
        List<Integer> ids = lire(tous, "$[*].id");
        assertThat(ids).containsExactly(sien.getId().intValue()).doesNotContain(autre.getId().intValue());

        mvc.perform(get("/api/cours").param("date", "2026-12-15").header("Authorization", jeton))
            .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/cours").param("date", LocalDate.of(2000, 1, 1).toString()).header("Authorization", jeton))
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void unEtudiantNeVoitQueLesCoursDeSaPromo() throws Exception {
        Promotion sienne = promotion();
        Eleve eleve = eleve(sienne);
        Cours deSaPromo = cours(prof(), sienne, salle());
        cours(prof(), promotion(), salle());

        MvcResult resultat = mvc.perform(get("/api/cours").header("Authorization", jeton(eleve.getCompte())))
            .andExpect(status().isOk()).andReturn();

        List<Integer> ids = lire(resultat, "$[*].id");
        assertThat(ids).containsExactly(deSaPromo.getId().intValue());
        mvc.perform(get("/api/cours/" + deSaPromo.getId()).header("Authorization", jeton(eleve.getCompte())))
            .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- feuilles d'émargement

    @Test
    void neConsulteNiNOuvreNiNeClotureLaFeuilleDUnAutreFormateur() throws Exception {
        Prof proprietaire = prof();
        Promotion promo = promotion();
        eleve(promo);
        Cours sien = cours(proprietaire, promo, salle());
        Integer feuille = lire(mvc.perform(post("/api/cours/" + sien.getId() + "/emargement")
                .header("Authorization", jeton(proprietaire.getCompte())))
            .andExpect(status().isCreated()).andReturn(), "$.id");
        String intrus = jeton(prof().getCompte());

        mvc.perform(post("/api/cours/" + sien.getId() + "/emargement").header("Authorization", intrus))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/cours/" + sien.getId() + "/emargement").header("Authorization", intrus))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/emargements/" + feuille + "/eleves").header("Authorization", intrus))
            .andExpect(status().isForbidden());
        mvc.perform(put("/api/emargements/" + feuille + "/cloturer").header("Authorization", intrus))
            .andExpect(status().isForbidden());

        mvc.perform(get("/api/emargements/" + feuille + "/eleves").header("Authorization", jeton(proprietaire.getCompte())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void unEtudiantNeSigneQuePourLuiMeme() throws Exception {
        Prof prof = prof();
        Promotion promo = promotion();
        Eleve moi = eleve(promo);
        Eleve camarade = eleve(promo);
        Cours c = cours(prof, promo, salle());
        Integer feuille = lire(mvc.perform(post("/api/cours/" + c.getId() + "/emargement")
                .header("Authorization", jeton(prof.getCompte())))
            .andReturn(), "$.id");
        String jeton = jeton(moi.getCompte());

        mvc.perform(put("/api/emargements/" + feuille + "/eleves/" + camarade.getId() + "/signer").header("Authorization", jeton))
            .andExpect(status().isForbidden());
        mvc.perform(put("/api/emargements/" + feuille + "/eleves/" + moi.getId() + "/signer").header("Authorization", jeton))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.signe").value(true));
    }
}
