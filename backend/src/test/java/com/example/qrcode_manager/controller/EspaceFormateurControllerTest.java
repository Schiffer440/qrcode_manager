package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Prof;
import com.example.qrcode_manager.entity.Promotion;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;

/** Espace du formateur (lot 5, ADR 0012) : ses promos et leurs élèves, jamais ceux des autres. */
class EspaceFormateurControllerTest extends AdministrationTestSupport {

    @Test
    void listeLesSeulesPromosDeSesCoursSansDoublon() throws Exception {
        Prof prof = prof();
        Promotion a = promotion();
        Promotion b = promotion();
        Promotion autre = promotion();
        cours(prof, a, salle());
        cours(prof, a, salle()); // deux cours avec la même promo : elle n'apparaît qu'une fois
        cours(prof, b, salle());
        cours(prof(), autre, salle());
        eleve(a);

        MvcResult resultat = mvc.perform(get("/api/me/promotions").header("Authorization", jeton(prof.getCompte())))
            .andExpect(status().isOk())
            .andReturn();

        List<Integer> ids = lire(resultat, "$[*].id");
        assertThat(ids).containsExactlyInAnyOrder(a.getId().intValue(), b.getId().intValue());
        List<Integer> effectif = lire(resultat, "$[?(@.id == " + a.getId() + ")].nombreEleves");
        assertThat(effectif).containsExactly(1);
    }

    @Test
    void unFormateurSansCoursNAAucunePromo() throws Exception {
        mvc.perform(get("/api/me/promotions").header("Authorization", jeton(prof().getCompte())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void listeLesElevesDUneDeSesPromosSansLeurMail() throws Exception {
        Prof prof = prof();
        Promotion promo = promotion();
        cours(prof, promo, salle());
        Eleve eleve = eleve(promo);

        MvcResult resultat = mvc.perform(get("/api/me/promotions/" + promo.getId() + "/eleves")
                .header("Authorization", jeton(prof.getCompte())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(eleve.getCompte().getId()))
            .andReturn();

        List<Map<String, Object>> eleves = lire(resultat, "$");
        assertThat(eleves.get(0)).containsOnlyKeys("id", "nom", "prenom");
    }

    /** La promo d'un autre formateur, ou une promo qui n'existe pas : même refus, rien n'est révélé. */
    @Test
    void refuseLesElevesDUnePromoSansCoursAvecLuiMemeSiElleNExistePas() throws Exception {
        Prof prof = prof();
        Promotion autre = promotion();
        cours(prof(), autre, salle());
        eleve(autre);
        String jeton = jeton(prof.getCompte());

        String autrePromo = mvc.perform(get("/api/me/promotions/" + autre.getId() + "/eleves").header("Authorization", jeton))
            .andExpect(status().isForbidden())
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String inexistante = mvc.perform(get("/api/me/promotions/" + Long.MAX_VALUE + "/eleves").header("Authorization", jeton))
            .andExpect(status().isForbidden())
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        // Mêmes corps (au champ « instance » près, qui reprend l'adresse) : rien ne distingue les deux cas.
        assertThat(sansInstance(autrePromo)).isEqualTo(sansInstance(inexistante));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "ETUDIANT"})
    void reserveAuxFormateurs(String role) throws Exception {
        Compte compte = compte(role);
        Promotion promo = promotion();

        mvc.perform(get("/api/me/promotions").header("Authorization", jeton(compte)))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/me/promotions/" + promo.getId() + "/eleves").header("Authorization", jeton(compte)))
            .andExpect(status().isForbidden());
    }

    @Test
    void refuseSansJeton() throws Exception {
        mvc.perform(get("/api/me/promotions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/promotions/1/eleves")).andExpect(status().isUnauthorized());
    }

    private static String sansInstance(String corps) {
        return corps.replaceAll("\"instance\":\"[^\"]*\",?", "");
    }
}
