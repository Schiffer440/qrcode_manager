package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Cours;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Prof;
import com.example.qrcode_manager.entity.Promotion;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Déroulé de la feuille d'émargement (ADR 0009, docs/api.md) : le formateur ouvre la feuille (liste
 * figée des élèves de la promo, tous absents), pointe les présents, demande les signatures, les suit,
 * puis valide ; l'élève noté présent signe depuis l'application.
 *
 * <p>Même comportement que les mocks du front (frontend/src/mocks/handlers.ts), qui servent de référence.
 * Chaque test a sa promo et ses élèves : les données de démo de la base locale ne gênent pas.
 */
class FeuilleEmargementControllerTest extends AdministrationTestSupport {

    /** Tracé valide minimal (attribut d d'un chemin SVG). */
    private static final String TRACE = "M10 20 L15 22.5 L30 25 M40 20 L45 30";

    private Prof prof;
    private String jetonProf;
    private Promotion promo;
    private Eleve alice;
    private Eleve bob;
    private Eleve ines;
    private Cours cours;

    @BeforeEach
    void preparer() {
        prof = prof();
        jetonProf = jeton(prof.getCompte());
        promo = promotion();
        // Créés dans le désordre alphabétique : la feuille doit être triée par nom.
        ines = eleve(promo, "Moreau", "Inès");
        bob = eleve(promo, "Petit", "Bob");
        alice = eleve(promo, "Durand", "Alice");
        cours = cours(prof, promo, salle());
    }

    private Eleve eleve(Promotion p, String nom, String prenom) {
        Eleve eleve = eleve(p);
        Compte compte = eleve.getCompte();
        compte.setNom(nom);
        compte.setPrenom(prenom);
        comptes.save(compte);
        return eleve;
    }

    // ---------------------------------------------------------------- requêtes

    private ResultActions action(String nom) throws Exception {
        return mvc.perform(post("/api/cours/" + cours.getId() + "/" + nom).header("Authorization", jetonProf));
    }

    private ResultActions ouvrir() throws Exception { return action("ouverture"); }
    private ResultActions fermer() throws Exception { return action("fermeture"); }
    private ResultActions demander() throws Exception { return action("demande-signature"); }
    private ResultActions valider() throws Exception { return action("validation"); }

    private ResultActions lignes() throws Exception {
        return mvc.perform(get("/api/cours/" + cours.getId() + "/emargements").header("Authorization", jetonProf));
    }

    /** Id de la ligne de l'élève sur la feuille du cours (elle doit être ouverte). */
    private Integer ligneDe(Eleve eleve) throws Exception {
        List<Integer> ids = lire(lignes().andReturn(), "$[?(@.etudiant.id == " + eleve.getCompte().getId() + ")].id");
        assertThat(ids).hasSize(1);
        return ids.getFirst();
    }

    private ResultActions pointer(Eleve eleve, String statut) throws Exception {
        return pointerLigne(ligneDe(eleve), "{\"statut\":\"" + statut + "\"}", jetonProf);
    }

    private ResultActions pointerLigne(Integer ligne, String corps, String jeton) throws Exception {
        return mvc.perform(patch("/api/emargements/" + ligne).header("Authorization", jeton)
            .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private ResultActions signer(Eleve eleve, String trace) throws Exception {
        return signer(cours, eleve, trace);
    }

    private ResultActions signer(Cours c, Eleve eleve, String trace) throws Exception {
        String corps = "{\"signature\":" + (trace == null ? "null" : "\"" + trace + "\"") + "}";
        return mvc.perform(post("/api/cours/" + c.getId() + "/signature").header("Authorization", jeton(eleve.getCompte()))
            .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private ResultActions demandesDe(Eleve eleve) throws Exception {
        return mvc.perform(get("/api/me/demandes-signature").header("Authorization", jeton(eleve.getCompte())));
    }

    private ResultActions historiqueDe(Eleve eleve) throws Exception {
        return mvc.perform(get("/api/me/emargements").header("Authorization", jeton(eleve.getCompte())));
    }

    private static String filtre(Eleve eleve) {
        return "$[?(@.etudiant.id == " + eleve.getCompte().getId() + ")]";
    }

    /** Feuille ouverte, Alice et Bob notés présents, Inès absente, demande de signature envoyée. */
    private void jusquALaDemande() throws Exception {
        ouvrir().andExpect(status().isOk());
        pointer(alice, "PRESENT").andExpect(status().isOk());
        pointer(bob, "PRESENT").andExpect(status().isOk());
        demander().andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- ouverture : liste figée

    @Test
    void lOuvertureCreeUneLigneAbsenteParEleveDeLaPromoTrieeParNom() throws Exception {
        eleve(promotion(), "Albert", "Hors promo");

        ouvrir().andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(cours.getId()))
            .andExpect(jsonPath("$.emargementOuvert").value(true))
            .andExpect(jsonPath("$.emargementOuvertLe").isNotEmpty())
            .andExpect(jsonPath("$.signatureDemandeeLe").doesNotExist())
            .andExpect(jsonPath("$.feuilleValideeLe").doesNotExist());

        MvcResult feuille = lignes().andExpect(status().isOk()).andReturn();
        assertThat((List<String>) lire(feuille, "$[*].etudiant.nom")).containsExactly("Durand", "Moreau", "Petit");
        // L'élève est désigné par l'id de son compte, pas par celui de sa fiche élève.
        assertThat((List<Integer>) lire(feuille, "$[*].etudiant.id")).containsExactly(
            alice.getCompte().getId().intValue(), ines.getCompte().getId().intValue(), bob.getCompte().getId().intValue());
        assertThat((List<String>) lire(feuille, "$[*].statut")).containsOnly("ABSENT");
        assertThat((List<Object>) lire(feuille, "$[*].scanneLe")).containsOnlyNulls();
        assertThat((List<Object>) lire(feuille, "$[*].signeLe")).containsOnlyNulls();
        assertThat((List<Object>) lire(feuille, "$[*].signature")).containsOnlyNulls();
        assertThat((String) lire(feuille, "$[0].etudiant.prenom")).isEqualTo("Alice");
    }

    @Test
    void laFeuilleEstVideTantQuElleNAJamaisEteOuverte() throws Exception {
        lignes().andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    /** ADR 0008 : la liste est figée à la première ouverture ; rouvrir ne la recalcule pas. */
    @Test
    void laReouvertureGardeLaListeEtLaDateDePremiereOuverture() throws Exception {
        String premiereOuverture = lire(ouvrir().andReturn(), "$.emargementOuvertLe");
        pointer(alice, "PRESENT").andExpect(status().isOk());
        fermer().andExpect(status().isOk()).andExpect(jsonPath("$.emargementOuvert").value(false));
        eleve(promo, "Zola", "Arrivé après");

        ouvrir().andExpect(status().isOk())
            .andExpect(jsonPath("$.emargementOuvert").value(true))
            .andExpect(jsonPath("$.emargementOuvertLe").value(premiereOuverture));
        MvcResult feuille = lignes().andReturn();
        assertThat((List<String>) lire(feuille, "$[*].etudiant.nom")).containsExactly("Durand", "Moreau", "Petit");
        assertThat((List<String>) lire(feuille, filtre(alice) + ".statut")).containsExactly("PRESENT");
    }

    // ---------------------------------------------------------------- droits

    @Test
    void unAutreFormateurNAccedeANiAgitSurLaFeuille() throws Exception {
        jusquALaDemande();
        Integer ligne = ligneDe(ines);
        String intrus = jeton(prof().getCompte());

        for (String nom : List.of("ouverture", "fermeture", "demande-signature", "validation")) {
            mvc.perform(post("/api/cours/" + cours.getId() + "/" + nom).header("Authorization", intrus))
                .andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/cours/" + cours.getId() + "/emargements").header("Authorization", intrus))
            .andExpect(status().isForbidden());
        pointerLigne(ligne, "{\"statut\":\"PRESENT\"}", intrus).andExpect(status().isForbidden());

        // Rien n'a changé.
        MvcResult feuille = lignes().andReturn();
        assertThat((List<String>) lire(feuille, filtre(ines) + ".statut")).containsExactly("ABSENT");
        mvc.perform(get("/api/cours/" + cours.getId()).header("Authorization", jetonProf))
            .andExpect(jsonPath("$.emargementOuvert").value(true))
            .andExpect(jsonPath("$.feuilleValideeLe").doesNotExist());
    }

    @Test
    void unCoursOuUneLigneInexistantsDonnent404() throws Exception {
        mvc.perform(post("/api/cours/999999999/ouverture").header("Authorization", jetonProf)).andExpect(status().isNotFound());
        mvc.perform(get("/api/cours/999999999/emargements").header("Authorization", jetonProf)).andExpect(status().isNotFound());
        pointerLigne(999_999_999, "{\"statut\":\"PRESENT\"}", jetonProf).andExpect(status().isNotFound());
    }

    /** La planification est à l'administration, la feuille au formateur (ADR 0013). */
    @Test
    void lAdministrationNOuvrePasLaFeuille() throws Exception {
        mvc.perform(post("/api/cours/" + cours.getId() + "/ouverture").header("Authorization", jetonAdmin()))
            .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- pointage

    @Test
    void lePointageRenseignePuisEffaceLHeureDePresence() throws Exception {
        ouvrir();
        String heure = lire(pointer(alice, "PRESENT").andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("PRESENT"))
            .andExpect(jsonPath("$.etudiant.nom").value("Durand"))
            .andReturn(), "$.scanneLe");
        assertThat(heure).isNotBlank();

        // Pointer de nouveau présent ne change pas l'heure de présence.
        pointer(alice, "PRESENT").andExpect(jsonPath("$.scanneLe").value(heure));

        pointer(alice, "ABSENT").andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("ABSENT"))
            .andExpect(jsonPath("$.scanneLe").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"statut\":\"RETARD\"}", "{\"statut\":\"present\"}", "{\"statut\":null}", "{}", "{\"statut\":1}"})
    void unStatutInconnuEstRefuse(String corps) throws Exception {
        ouvrir();
        pointerLigne(ligneDe(alice), corps, jetonProf).andExpect(status().isBadRequest());
    }

    @Test
    void lePointageEstRefuseSurUneFeuilleFermee() throws Exception {
        ouvrir();
        Integer ligne = ligneDe(alice);
        fermer();

        pointerLigne(ligne, "{\"statut\":\"PRESENT\"}", jetonProf).andExpect(status().isConflict());
        assertThat((List<String>) lire(lignes().andReturn(), filtre(alice) + ".statut")).containsExactly("ABSENT");
    }

    // ---------------------------------------------------------------- demande de signature

    @Test
    void laDemandeExigeUneFeuilleOuverteEtAuMoinsUnPresent() throws Exception {
        demander().andExpect(status().isConflict());

        ouvrir();
        demander().andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("Notez au moins un élève présent."));

        pointer(alice, "PRESENT");
        fermer();
        demander().andExpect(status().isConflict());
    }

    @Test
    void laDemandeEstEnregistreeUneSeuleFois() throws Exception {
        ouvrir();
        pointer(alice, "PRESENT");
        String demandee = lire(demander().andExpect(status().isOk())
            .andExpect(jsonPath("$.emargementOuvert").value(true))
            .andReturn(), "$.signatureDemandeeLe");
        assertThat(demandee).isNotBlank();

        demander().andExpect(status().isOk()).andExpect(jsonPath("$.signatureDemandeeLe").value(demandee));
        mvc.perform(get("/api/cours/" + cours.getId()).header("Authorization", jetonProf))
            .andExpect(jsonPath("$.signatureDemandeeLe").value(demandee));
    }

    // ---------------------------------------------------------------- côté élève

    @Test
    void seulsLesPresentsVoientLaDemandeDeSignature() throws Exception {
        ouvrir();
        pointer(alice, "PRESENT");
        demandesDe(alice).andExpect(jsonPath("$.length()").value(0));

        String demandee = lire(demander().andReturn(), "$.signatureDemandeeLe");

        MvcResult demandes = demandesDe(alice).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].cours.id").value(cours.getId()))
            .andExpect(jsonPath("$[0].cours.nomCours").value("Cours de test"))
            .andExpect(jsonPath("$[0].demandeeLe").value(demandee))
            .andReturn();
        // Le cours a lieu le 15 décembre de 9 h à 12 h, heure de Paris.
        assertThat(OffsetDateTime.parse(lire(demandes, "$[0].cours.debut"))).isEqualTo(OffsetDateTime.parse("2026-12-15T09:00+01:00"));
        assertThat(OffsetDateTime.parse(lire(demandes, "$[0].cours.fin"))).isEqualTo(OffsetDateTime.parse("2026-12-15T12:00+01:00"));
        demandesDe(ines).andExpect(jsonPath("$.length()").value(0));
        demandesDe(eleve(promotion())).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void leDerouleCompletDuPointageALaValidation() throws Exception {
        jusquALaDemande();

        signer(alice, TRACE).andExpect(status().isOk())
            .andExpect(jsonPath("$.etudiant.id").value(alice.getCompte().getId()))
            .andExpect(jsonPath("$.statut").value("PRESENT"))
            .andExpect(jsonPath("$.signeLe").isNotEmpty())
            .andExpect(jsonPath("$.signature").value(TRACE));
        demandesDe(alice).andExpect(jsonPath("$.length()").value(0));
        demandesDe(bob).andExpect(jsonPath("$.length()").value(1));

        // Le formateur voit la signature arriver sur sa feuille.
        MvcResult avant = lignes().andReturn();
        assertThat((List<String>) lire(avant, filtre(alice) + ".signature")).containsExactly(TRACE);
        assertThat((List<Object>) lire(avant, filtre(bob) + ".signeLe")).containsOnlyNulls();

        String validee = lire(valider().andExpect(status().isOk())
            .andExpect(jsonPath("$.emargementOuvert").value(false))
            .andReturn(), "$.feuilleValideeLe");
        assertThat(validee).isNotBlank();

        // Bob, présent mais sans signature, passe absent ; Alice reste présente et signée.
        MvcResult apres = lignes().andReturn();
        assertThat((List<String>) lire(apres, filtre(alice) + ".statut")).containsExactly("PRESENT");
        assertThat((List<String>) lire(apres, filtre(bob) + ".statut")).containsExactly("ABSENT");
        assertThat((List<Object>) lire(apres, filtre(bob) + ".scanneLe")).containsOnlyNulls();
        assertThat((List<String>) lire(apres, filtre(ines) + ".statut")).containsExactly("ABSENT");
        demandesDe(bob).andExpect(jsonPath("$.length()").value(0));

        mvc.perform(get("/api/cours/" + cours.getId()).header("Authorization", jetonProf))
            .andExpect(jsonPath("$.feuilleValideeLe").value(validee))
            .andExpect(jsonPath("$.emargementOuvert").value(false));
        historiqueDe(alice).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].cours.id").value(cours.getId()))
            .andExpect(jsonPath("$[0].statut").value("PRESENT"))
            .andExpect(jsonPath("$[0].signeLe").isNotEmpty());
        historiqueDe(bob).andExpect(jsonPath("$[0].statut").value("ABSENT"))
            .andExpect(jsonPath("$[0].signeLe").doesNotExist());
    }

    @Test
    void unElevePointeApresLaDemandePeutSigner() throws Exception {
        jusquALaDemande();
        pointer(ines, "PRESENT").andExpect(status().isOk());

        demandesDe(ines).andExpect(jsonPath("$.length()").value(1));
        signer(ines, TRACE).andExpect(status().isOk());
    }

    @Test
    void laSignatureSuitLOrdreDesRefusDuContrat() throws Exception {
        ouvrir();
        pointer(alice, "PRESENT");

        // Pas encore de demande.
        signer(alice, TRACE).andExpect(status().isConflict());
        demander();
        // Pas noté présent.
        signer(ines, TRACE).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.detail").value("Le formateur ne vous a pas noté présent à ce cours."));
        // Pas sur la feuille : autre promo, ou cours inexistant (rien n'est révélé).
        signer(eleve(promotion()), TRACE).andExpect(status().isForbidden());
        signer(cours(prof(), promotion(), salle()), alice, TRACE).andExpect(status().isForbidden());
        // Tracé invalide : refusé avant tout le reste, même pour un élève qui n'est pas sur la feuille.
        signer(eleve(promotion()), "<svg/>").andExpect(status().isBadRequest());

        signer(alice, TRACE).andExpect(status().isOk());
        // Déjà signé : la signature n'est pas écrasée.
        signer(alice, "M1 1").andExpect(status().isConflict());
        assertThat((List<String>) lire(lignes().andReturn(), filtre(alice) + ".signature")).containsExactly(TRACE);
    }

    @Test
    void uneFeuilleFermeeSuspendLaSignatureJusquALaReouverture() throws Exception {
        jusquALaDemande();
        fermer().andExpect(status().isOk());

        demandesDe(alice).andExpect(jsonPath("$.length()").value(0));
        signer(alice, TRACE).andExpect(status().isConflict());

        ouvrir().andExpect(status().isOk());
        demandesDe(alice).andExpect(jsonPath("$.length()").value(1));
        signer(alice, TRACE).andExpect(status().isOk());
    }

    /** Sans journal des corrections, repasser absent une ligne signée effacerait la preuve (ADR 0008). */
    @Test
    void unePresenceSigneeNePeutPasRepasserAbsente() throws Exception {
        jusquALaDemande();
        signer(alice, TRACE);

        pointer(alice, "ABSENT").andExpect(status().isConflict());
        MvcResult feuille = lignes().andReturn();
        assertThat((List<String>) lire(feuille, filtre(alice) + ".statut")).containsExactly("PRESENT");
        assertThat((List<String>) lire(feuille, filtre(alice) + ".signature")).containsExactly(TRACE);
    }

    // ---------------------------------------------------------------- tracé de signature

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "   ",
        "<svg onload=alert(1)>",
        "M10 20 L15 22 <script>",
        // matches() et non find() : un tracé valide suivi ou précédé d'autre chose est refusé.
        "M10 20 L15 22\\\" onload=\\\"alert(1)",
        "x M10 20",
        "M10 20 Z",
        "M-10 20",
        "M10.25 20",
        "M10 20 C1 2",
        "L10 20",
    })
    void unTraceHorsGrammaireEstRefuse(String trace) throws Exception {
        jusquALaDemande();
        signer(alice, trace).andExpect(status().isBadRequest());
        demandesDe(alice).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void unTraceAbsentEstRefuse() throws Exception {
        jusquALaDemande();
        signer(alice, null).andExpect(status().isBadRequest());
    }

    /** 20 000 caractères au plus ; au plus long, le tracé reste vérifié sans déborder la pile. */
    @Test
    void laLongueurDuTraceEstBornee() throws Exception {
        jusquALaDemande();
        String auPlusLong = traceDeLongueur(20_000);
        signer(bob, auPlusLong + " L1 1").andExpect(status().isBadRequest());

        signer(alice, auPlusLong).andExpect(status().isOk());
        assertThat((List<String>) lire(lignes().andReturn(), filtre(alice) + ".signature")).containsExactly(auPlusLong);
    }

    /** Tracé valide d'exactement cette longueur : « M1 1 » suivi de points « L1 1 », complété par des chiffres. */
    private static String traceDeLongueur(int longueur) {
        StringBuilder trace = new StringBuilder("M1 1");
        while (trace.length() + 5 <= longueur) {
            trace.append(" L1 1");
        }
        // Allonge les dernières coordonnées pour tomber pile sur la longueur voulue.
        trace.append("1".repeat(longueur - trace.length()));
        assertThat(trace).hasSize(longueur);
        return trace.toString();
    }

    // ---------------------------------------------------------------- validation

    @Test
    void laValidationExigeUneFeuilleOuverteEtLaDemandeDeSignature() throws Exception {
        valider().andExpect(status().isConflict());

        ouvrir();
        pointer(alice, "PRESENT");
        // Valider ici ferait passer Alice absente sans qu'elle ait pu signer.
        valider().andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("Demandez la signature aux présents avant de valider la feuille."));
        assertThat((List<String>) lire(lignes().andReturn(), filtre(alice) + ".statut")).containsExactly("PRESENT");
    }

    /** Personne n'est venu : rien à perdre, la validation est possible sans demande. */
    @Test
    void sansAucunPresentLaValidationEstPossibleSansDemande() throws Exception {
        ouvrir();
        valider().andExpect(status().isOk()).andExpect(jsonPath("$.feuilleValideeLe").isNotEmpty());
    }

    @Test
    void uneFeuilleValideeNeChangePlus() throws Exception {
        jusquALaDemande();
        signer(alice, TRACE);
        Integer ligneIne = ligneDe(ines);
        valider().andExpect(status().isOk());

        valider().andExpect(status().isConflict());
        ouvrir().andExpect(status().isConflict());
        fermer().andExpect(status().isConflict());
        demander().andExpect(status().isConflict());
        pointerLigne(ligneIne, "{\"statut\":\"PRESENT\"}", jetonProf).andExpect(status().isConflict());
        signer(bob, TRACE).andExpect(status().isConflict());

        MvcResult feuille = lignes().andReturn();
        assertThat((List<String>) lire(feuille, "$[*].statut")).containsExactly("PRESENT", "ABSENT", "ABSENT");
        // La colonne valide (V1) suit la validation.
        assertThat(jdbc.queryForObject("select valide from emargement where cours = ?", Boolean.class, cours.getId())).isTrue();
    }
}
