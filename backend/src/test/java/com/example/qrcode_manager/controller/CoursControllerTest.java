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
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Cours : planification par l'administration (ADR 0013), forme du contrat ({@code Cours} dans models.ts),
 * créneaux déjà pris, cours figé une fois sa feuille ouverte, et droits tirés du jeton (ADR 0011).
 *
 * <p>Le cours de test du socle ({@link AdministrationTestSupport#cours}) a lieu le 15 décembre 2026
 * de 9 h à 12 h, heure de Paris (UTC+1 en hiver).
 */
class CoursControllerTest extends AdministrationTestSupport {

    /** 15 décembre 2026 à Paris (UTC+1). */
    private static final String JOUR = "2026-12-15";

    private static String instant(String heure) {
        return JOUR + "T" + heure + ":00+01:00";
    }

    private static String corps(String nomCoursJson, String debutJson, String finJson, Promotion promo, Salle salle, Prof prof) {
        return "{\"nomCours\":" + nomCoursJson + ",\"debut\":" + debutJson + ",\"fin\":" + finJson
            + ",\"promotionId\":" + promo.getId() + ",\"salleId\":" + salle.getId()
            + ",\"profId\":" + prof.getCompte().getId() + "}";
    }

    /** Cours valide de la promo, dans la salle, avec ce formateur, de debut à fin (« 09:00 ») le 15 décembre. */
    private static String corps(String debut, String fin, Promotion promo, Salle salle, Prof prof) {
        return corps("\"Cours planifié\"", "\"" + instant(debut) + "\"", "\"" + instant(fin) + "\"", promo, salle, prof);
    }

    private ResultActions creer(String jeton, String corps) throws Exception {
        return mvc.perform(post("/api/cours").header("Authorization", jeton).contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private ResultActions creer(String corps) throws Exception {
        return creer(jetonAdmin(), corps);
    }

    private ResultActions modifier(Long id, String corps) throws Exception {
        return mvc.perform(put("/api/cours/" + id).header("Authorization", jetonAdmin())
            .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private Integer ouvrirLaFeuille(Cours c) throws Exception {
        return lire(mvc.perform(post("/api/cours/" + c.getId() + "/emargement")
                .header("Authorization", jeton(c.getProf().getCompte())))
            .andExpect(status().isCreated()).andReturn(), "$.id");
    }

    // ---------------------------------------------------------------- création par l'administration

    @Test
    void lAdministrationPlanifieUnCoursEtLeRecoitSousLaFormeDuContrat() throws Exception {
        Promotion promo = promotion();
        Salle salle = salle();
        Prof prof = prof();

        MvcResult resultat = creer(corps("\"  Architecture logicielle \"", "\"" + instant("09:00") + "\"",
                "\"" + instant("12:30") + "\"", promo, salle, prof))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.nomCours").value("Architecture logicielle"))
            .andExpect(jsonPath("$.promotion.id").value(promo.getId()))
            .andExpect(jsonPath("$.promotion.nom").value(promo.getNom()))
            .andExpect(jsonPath("$.salle.id").value(salle.getId()))
            .andExpect(jsonPath("$.salle.numero").value(salle.getNumero()))
            // Le formateur est désigné par l'id de son compte, comme dans le reste de l'administration.
            .andExpect(jsonPath("$.prof.id").value(prof.getCompte().getId()))
            .andExpect(jsonPath("$.prof.nom").value("Test"))
            .andExpect(jsonPath("$.prof.prenom").value("Compte"))
            .andExpect(jsonPath("$.emargementOuvert").value(false))
            .andExpect(jsonPath("$.emargementOuvertLe").doesNotExist())
            .andExpect(jsonPath("$.signatureDemandeeLe").doesNotExist())
            .andExpect(jsonPath("$.feuilleValideeLe").doesNotExist())
            .andReturn();

        String debut = lire(resultat, "$.debut");
        String fin = lire(resultat, "$.fin");
        assertThat(OffsetDateTime.parse(debut)).isEqualTo(OffsetDateTime.parse(instant("09:00")));
        assertThat(debut).endsWith("+01:00");
        assertThat(OffsetDateTime.parse(fin)).isEqualTo(OffsetDateTime.parse(instant("12:30")));

        Integer id = lire(resultat, "$.id");
        relireDepuisLaBase();
        Cours enBase = cours.findById(id.longValue()).orElseThrow();
        assertThat(enBase.getJour()).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(enBase.getHeureDebut()).isEqualTo(LocalTime.of(9, 0));
        assertThat(enBase.getHeureFin()).isEqualTo(LocalTime.of(12, 30));
        assertThat(enBase.getProf().getId()).isEqualTo(prof.getId());
    }

    /** Un instant en UTC est ramené à l'heure de Paris, été comme hiver ; les secondes sont ignorées. */
    @Test
    void ramèneLesHorairesALHeureDeParisEnEte() throws Exception {
        MvcResult resultat = creer(corps("\"Cours d'été\"", "\"2026-07-01T07:00:42Z\"", "\"2026-07-01T09:30:00Z\"",
                promotion(), salle(), prof()))
            .andExpect(status().isCreated())
            .andReturn();

        assertThat((String) lire(resultat, "$.debut")).endsWith("+02:00");
        Integer id = lire(resultat, "$.id");
        relireDepuisLaBase();
        Cours enBase = cours.findById(id.longValue()).orElseThrow();
        assertThat(enBase.getJour()).isEqualTo(LocalDate.of(2026, 7, 1));
        assertThat(enBase.getHeureDebut()).isEqualTo(LocalTime.of(9, 0));
        assertThat(enBase.getHeureFin()).isEqualTo(LocalTime.of(11, 30));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"   \""})
    void refuseUnCoursSansNom(String nomCours) throws Exception {
        creer(corps(nomCours, "\"" + instant("09:00") + "\"", "\"" + instant("10:00") + "\"", promotion(), salle(), prof()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.nomCours").isNotEmpty());
    }

    @Test
    void refuseUnNomDePlusDe200Caracteres() throws Exception {
        creer(corps("\"" + "x".repeat(201) + "\"", "\"" + instant("09:00") + "\"", "\"" + instant("10:00") + "\"",
                promotion(), salle(), prof()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.nomCours").isNotEmpty());
    }

    @Test
    void refuseDesHorairesAbsentsOuIllisibles() throws Exception {
        creer(corps("\"Cours\"", "null", "\"" + instant("10:00") + "\"", promotion(), salle(), prof()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champs.debut").isNotEmpty());
        creer(corps("\"Cours\"", "\"demain matin\"", "\"" + instant("10:00") + "\"", promotion(), salle(), prof()))
            .andExpect(status().isBadRequest());
        // Sans fuseau, l'instant serait ambigu.
        creer(corps("\"Cours\"", "\"2026-12-15T09:00:00\"", "\"" + instant("10:00") + "\"", promotion(), salle(), prof()))
            .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"09:00", "08:30"})
    void refuseUneFinQuiNEstPasApresLeDebut(String fin) throws Exception {
        creer(corps("09:00", fin, promotion(), salle(), prof()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("L'heure de fin doit être après l'heure de début."));
    }

    /** 22 h 30 → 23 h 30 en UTC, c'est 23 h 30 → 0 h 30 à Paris : deux jours différents. */
    @Test
    void refuseUnCoursQuiFinitLeLendemainAParis() throws Exception {
        creer(corps("\"Cours\"", "\"2026-12-15T22:30:00Z\"", "\"2026-12-15T23:30:00Z\"", promotion(), salle(), prof()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Le cours doit commencer et finir le même jour."));
    }

    @Test
    void refuseUnePromoUneSalleOuUnFormateurInconnusEn400() throws Exception {
        Promotion promoInconnue = new Promotion();
        promoInconnue.setId(Long.MAX_VALUE);
        Salle salleInconnue = new Salle();
        salleInconnue.setId(Long.MAX_VALUE);

        creer(corps("09:00", "10:00", promoInconnue, salle(), prof()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Promotion inconnue."));
        creer(corps("09:00", "10:00", promotion(), salleInconnue, prof()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Salle inconnue."));
    }

    /** profId est l'id d'un compte : celui d'un étudiant, ou d'un formateur sans fiche, n'est pas un formateur. */
    @Test
    void refuseUnCompteQuiNEstPasCeluiDUnFormateur() throws Exception {
        Eleve eleve = eleve(promotion());
        Prof faux = new Prof();
        faux.setCompte(eleve.getCompte());
        Prof sansFiche = new Prof();
        sansFiche.setCompte(compte("PROF"));

        for (Prof prof : List.of(faux, sansFiche)) {
            creer(corps("09:00", "10:00", promotion(), salle(), prof))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Formateur inconnu."));
        }
    }

    // ---------------------------------------------------------------- créneaux déjà pris

    @Test
    void refuseUneSalleDejaOccupee() throws Exception {
        Salle salle = salle();
        cours(prof(), promotion(), salle);

        creer(corps("11:00", "13:00", promotion(), salle, prof()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value(
                "La salle " + salle.getNumero() + " est déjà occupée de 9 h 00 à 12 h 00 (Cours de test)."));
    }

    @Test
    void refuseUnFormateurDejaEnCours() throws Exception {
        Prof prof = prof();
        cours(prof, promotion(), salle());

        creer(corps("08:00", "09:30", promotion(), salle(), prof))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("Compte Test a déjà un cours de 9 h 00 à 12 h 00 (Cours de test)."));
    }

    @Test
    void refuseUnePromoDejaEnCours() throws Exception {
        Promotion promo = promotion();
        cours(prof(), promo, salle());

        // Créneau qui englobe entièrement l'autre.
        creer(corps("08:00", "13:00", promo, salle(), prof()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("La promo " + promo.getNom() + " a déjà un cours de 9 h 00 à 12 h 00 (Cours de test)."));
    }

    /** Fin à 12 h et début à 12 h ne se chevauchent pas ; un autre jour non plus. */
    @Test
    void accepteUnCoursQuiCommenceQuandLAutreFinitOuUnAutreJour() throws Exception {
        Promotion promo = promotion();
        Salle salle = salle();
        Prof prof = prof();
        cours(prof, promo, salle);

        creer(corps("12:00", "13:00", promo, salle, prof)).andExpect(status().isCreated());
        creer(corps("\"Lendemain\"", "\"2026-12-16T09:00:00+01:00\"", "\"2026-12-16T12:00:00+01:00\"", promo, salle, prof))
            .andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- modification et suppression

    @Test
    void modifieUnCoursSansSeGenerLuiMeme() throws Exception {
        Promotion promo = promotion();
        Salle salle = salle();
        Prof prof = prof();
        Cours c = cours(prof, promo, salle);
        Prof autreProf = prof();

        // Mêmes salle, promo et horaires que lui-même : pas un conflit.
        modifier(c.getId(), corps("\"Renommé\"", "\"" + instant("09:00") + "\"", "\"" + instant("11:00") + "\"",
                promo, salle, autreProf))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nomCours").value("Renommé"))
            .andExpect(jsonPath("$.prof.id").value(autreProf.getCompte().getId()));

        relireDepuisLaBase();
        Cours enBase = cours.findById(c.getId()).orElseThrow();
        assertThat(enBase.getHeureFin()).isEqualTo(LocalTime.of(11, 0));
        assertThat(enBase.getProf().getId()).isEqualTo(autreProf.getId());
    }

    @Test
    void refuseUneModificationQuiTombeSurUnCreneauPris() throws Exception {
        Salle salle = salle();
        cours(prof(), promotion(), salle);
        Cours aDeplacer = cours(prof(), promotion(), salle());

        modifier(aDeplacer.getId(), corps("10:00", "11:00", aDeplacer.getPromotion(), salle, aDeplacer.getProf()))
            .andExpect(status().isConflict());
    }

    @Test
    void supprimeUnCoursDontLaFeuilleNAJamaisEteOuverte() throws Exception {
        Cours c = cours(prof(), promotion(), salle());

        mvc.perform(delete("/api/cours/" + c.getId()).header("Authorization", jetonAdmin()))
            .andExpect(status().isNoContent());

        relireDepuisLaBase();
        assertThat(cours.findById(c.getId())).isEmpty();
    }

    /** La feuille ouverte prouve la présence à ce cours-là : ni ses horaires ni le cours ne changent ensuite. */
    @Test
    void unCoursDontLaFeuilleAEteOuverteEstFige() throws Exception {
        Promotion promo = promotion();
        eleve(promo);
        Cours c = cours(prof(), promo, salle());
        ouvrirLaFeuille(c);
        String jeton = jetonAdmin();

        modifier(c.getId(), corps("10:00", "11:00", promo, c.getSalle(), c.getProf()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value(
                "La feuille d'émargement de ce cours a déjà été ouverte : il ne peut plus être modifié ni supprimé."));
        mvc.perform(delete("/api/cours/" + c.getId()).header("Authorization", jeton))
            .andExpect(status().isConflict());

        relireDepuisLaBase();
        assertThat(cours.findById(c.getId())).get().extracting(Cours::getHeureDebut).isEqualTo(LocalTime.of(9, 0));
    }

    @Test
    void modifierOuSupprimerUnCoursInexistantDonne404() throws Exception {
        modifier(Long.MAX_VALUE, corps("09:00", "10:00", promotion(), salle(), prof()))
            .andExpect(status().isNotFound());
        mvc.perform(delete("/api/cours/" + Long.MAX_VALUE).header("Authorization", jetonAdmin()))
            .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- droits

    /** Planifier est réservé à l'administration : même son propre cours, un formateur ne le crée ni ne le change. */
    @Test
    void niUnFormateurNiUnEtudiantNePlanifient() throws Exception {
        Prof moi = prof();
        Promotion promo = promotion();
        Eleve eleve = eleve(promo);
        Cours sien = cours(moi, promo, salle());
        String corps = corps("14:00", "15:00", promo, salle(), moi);

        for (Compte compte : List.of(moi.getCompte(), eleve.getCompte())) {
            String jeton = jeton(compte);
            creer(jeton, corps).andExpect(status().isForbidden());
            mvc.perform(put("/api/cours/" + sien.getId()).header("Authorization", jeton)
                    .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isForbidden());
            mvc.perform(delete("/api/cours/" + sien.getId()).header("Authorization", jeton))
                .andExpect(status().isForbidden());
        }

        relireDepuisLaBase();
        assertThat(cours.findById(sien.getId())).get().extracting(Cours::getHeureDebut).isEqualTo(LocalTime.of(9, 0));
    }

    @Test
    void sansJetonRienNEstPossible() throws Exception {
        mvc.perform(post("/api/cours").contentType(MediaType.APPLICATION_JSON)
                .content(corps("09:00", "10:00", promotion(), salle(), prof())))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void unFormateurNeLitPasLeCoursDUnAutre() throws Exception {
        Cours sienAutre = cours(prof(), promotion(), salle());

        mvc.perform(get("/api/cours/" + sienAutre.getId()).header("Authorization", jeton(prof().getCompte())))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/cours/" + sienAutre.getId()).header("Authorization", jeton(sienAutre.getProf().getCompte())))
            .andExpect(status().isOk());
        mvc.perform(get("/api/cours/" + sienAutre.getId()).header("Authorization", jetonAdmin()))
            .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- listes

    @Test
    void laListeNeContientQueLesCoursDuFormateurEtSeFiltreParJour() throws Exception {
        Prof moi = prof();
        Cours sien = cours(moi, promotion(), salle());
        Cours autre = cours(prof(), promotion(), salle());
        String jeton = jeton(moi.getCompte());

        MvcResult tous = mvc.perform(get("/api/cours").header("Authorization", jeton)).andExpect(status().isOk()).andReturn();
        List<Integer> ids = lire(tous, "$[*].id");
        assertThat(ids).containsExactly(sien.getId().intValue()).doesNotContain(autre.getId().intValue());

        mvc.perform(get("/api/cours").param("date", JOUR).header("Authorization", jeton))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].prof.id").value(moi.getCompte().getId()));
        mvc.perform(get("/api/cours").param("date", LocalDate.of(2000, 1, 1).toString()).header("Authorization", jeton))
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void lAdministrationVoitTousLesCoursAvecLEtatDeLeurFeuille() throws Exception {
        Promotion promo = promotion();
        eleve(promo);
        Cours ouvert = cours(prof(), promo, salle());
        Cours jamaisOuvert = cours(prof(), promotion(), salle());
        ouvrirLaFeuille(ouvert);

        MvcResult resultat = mvc.perform(get("/api/cours").param("date", JOUR).header("Authorization", jetonAdmin()))
            .andExpect(status().isOk()).andReturn();

        String filtreOuvert = "$[?(@.id == " + ouvert.getId() + ")]";
        String filtreFerme = "$[?(@.id == " + jamaisOuvert.getId() + ")]";
        assertThat((List<Boolean>) lire(resultat, filtreOuvert + ".emargementOuvert")).containsExactly(true);
        assertThat((List<Object>) lire(resultat, filtreOuvert + ".emargementOuvertLe")).doesNotContainNull().hasSize(1);
        assertThat((List<Boolean>) lire(resultat, filtreFerme + ".emargementOuvert")).containsExactly(false);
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
        Integer feuille = ouvrirLaFeuille(sien);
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

    /** La planification est à l'administration, la feuille au formateur : l'administration n'ouvre pas la feuille. */
    @Test
    void lAdministrationNOuvrePasLaFeuille() throws Exception {
        Cours c = cours(prof(), promotion(), salle());

        mvc.perform(post("/api/cours/" + c.getId() + "/emargement").header("Authorization", jetonAdmin()))
            .andExpect(status().isForbidden());
    }

    @Test
    void unEtudiantNeSigneQuePourLuiMeme() throws Exception {
        Prof prof = prof();
        Promotion promo = promotion();
        Eleve moi = eleve(promo);
        Eleve camarade = eleve(promo);
        Cours c = cours(prof, promo, salle());
        Integer feuille = ouvrirLaFeuille(c);
        String jeton = jeton(moi.getCompte());

        mvc.perform(put("/api/emargements/" + feuille + "/eleves/" + camarade.getId() + "/signer").header("Authorization", jeton))
            .andExpect(status().isForbidden());
        mvc.perform(put("/api/emargements/" + feuille + "/eleves/" + moi.getId() + "/signer").header("Authorization", jeton))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.signe").value(true));
    }
}
