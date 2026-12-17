package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.qrcode_manager.entity.Cours;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Prof;
import com.example.qrcode_manager.entity.Promotion;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * QR code de la fenêtre de signature (ADR 0016) : jeton affiché sur l'ordinateur de l'élève, scan public par
 * le téléphone, vérification du laissez-passer une fois connecté. Le QR n'ouvre aucun droit : la signature
 * reste soumise à tous les contrôles de POST /cours/{id}/signature.
 *
 * <p>Horloge réelle : un jeton reste accepté pendant la fenêtre suivante, donc un test qui passe d'une
 * fenêtre à l'autre ne le rend pas fragile. Les expirations sont testées dans JetonsQrSignatureTest.
 */
class QrSignatureControllerTest extends AdministrationTestSupport {

    private static final String TRACE = "M10 20 L15 22.5 L30 25";

    private String jetonProf;
    private Eleve alice;
    private Eleve bob;
    private Cours cours;

    @BeforeEach
    void preparer() throws Exception {
        Prof prof = prof();
        jetonProf = jeton(prof.getCompte());
        Promotion promo = promotion();
        alice = eleve(promo);
        bob = eleve(promo);
        cours = cours(prof, promo, salle());
    }

    // ---------------------------------------------------------------- requêtes

    private ResultActions actionProf(String nom) throws Exception {
        return mvc.perform(post("/api/cours/" + cours.getId() + "/" + nom).header("Authorization", jetonProf));
    }

    /** Feuille ouverte, Alice notée présente (Bob absent), demande de signature envoyée. */
    private void aliceDoitSigner() throws Exception {
        actionProf("ouverture").andExpect(status().isOk());
        List<Integer> ids = lire(mvc.perform(get("/api/cours/" + cours.getId() + "/emargements")
            .header("Authorization", jetonProf)).andReturn(), "$[?(@.etudiant.id == " + alice.getCompte().getId() + ")].id");
        mvc.perform(patch("/api/emargements/" + ids.getFirst()).header("Authorization", jetonProf)
            .contentType(MediaType.APPLICATION_JSON).content("{\"statut\":\"PRESENT\"}")).andExpect(status().isOk());
        actionProf("demande-signature").andExpect(status().isOk());
    }

    private ResultActions qr(Eleve eleve) throws Exception {
        return qr(cours.getId(), eleve);
    }

    private ResultActions qr(Long coursId, Eleve eleve) throws Exception {
        return mvc.perform(get("/api/cours/" + coursId + "/qr-signature").header("Authorization", jeton(eleve.getCompte())));
    }

    private String jetonQr(Eleve eleve) throws Exception {
        return lire(qr(eleve).andExpect(status().isOk()).andReturn(), "$.jeton");
    }

    private ResultActions scanner(String corps) throws Exception {
        return mvc.perform(post("/api/qr-signature/scan").contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private String passe(String jetonQr) throws Exception {
        return lire(scanner("{\"jeton\":\"" + jetonQr + "\"}").andExpect(status().isOk()).andReturn(), "$.passe");
    }

    private ResultActions verifier(Long coursId, Eleve eleve, String corps) throws Exception {
        return mvc.perform(post("/api/cours/" + coursId + "/qr-signature/verification")
            .header("Authorization", jeton(eleve.getCompte()))
            .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private ResultActions verifier(Eleve eleve, String passe) throws Exception {
        return verifier(cours.getId(), eleve, "{\"passe\":\"" + passe + "\"}");
    }

    // ---------------------------------------------------------------- parcours

    @Test
    void parcoursCompletDuQrALaSignatureSurLeTelephone() throws Exception {
        aliceDoitSigner();

        String jeton = lire(qr(alice).andExpect(status().isOk())
            .andExpect(jsonPath("$.expireLe").isNotEmpty()).andReturn(), "$.jeton");
        // Scan sans connexion.
        scanner("{\"jeton\":\"" + jeton + "\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.coursId").value(cours.getId()))
            .andExpect(jsonPath("$.passe").isNotEmpty())
            .andExpect(jsonPath("$.expireLe").isNotEmpty());
        verifier(alice, passe(jeton)).andExpect(status().isOk())
            .andExpect(jsonPath("$.cours.id").value(cours.getId()))
            .andExpect(jsonPath("$.cours.nomCours").value("Cours de test"))
            .andExpect(jsonPath("$.demandeeLe").isNotEmpty());

        mvc.perform(post("/api/cours/" + cours.getId() + "/signature").header("Authorization", jeton(alice.getCompte()))
            .contentType(MediaType.APPLICATION_JSON).content("{\"signature\":\"" + TRACE + "\"}")).andExpect(status().isOk());

        // Une fois signé, ni nouveau QR, ni vérification : la page du téléphone affiche « déjà signé ».
        qr(alice).andExpect(status().isConflict());
        verifier(alice, passe(jeton)).andExpect(status().isConflict());
    }

    @Test
    void leScanEstPublicMemeAvecUnJetonDeConnexionInvalide() throws Exception {
        aliceDoitSigner();
        String jeton = jetonQr(alice);

        mvc.perform(post("/api/qr-signature/scan").header("Authorization", "Bearer jeton-expire-ou-falsifie")
                .contentType(MediaType.APPLICATION_JSON).content("{\"jeton\":\"" + jeton + "\"}"))
            .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- jeton du QR

    @Test
    void pasDeQrSansSignatureAttendue() throws Exception {
        // Feuille jamais ouverte.
        qr(alice).andExpect(status().isConflict());
        actionProf("ouverture").andExpect(status().isOk());
        // Pas encore de demande.
        qr(alice).andExpect(status().isConflict());

        aliceDoitSigner();
        // Bob n'est pas noté présent ; un élève d'une autre promo et un cours inexistant donnent la même réponse.
        qr(bob).andExpect(status().isConflict());
        qr(eleve(promotion())).andExpect(status().isConflict());
        qr(Long.MAX_VALUE, alice).andExpect(status().isConflict());

        actionProf("fermeture").andExpect(status().isOk());
        qr(alice).andExpect(status().isConflict());
    }

    @Test
    void leQrEstReserveALEleve() throws Exception {
        aliceDoitSigner();

        mvc.perform(get("/api/cours/" + cours.getId() + "/qr-signature")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/cours/" + cours.getId() + "/qr-signature").header("Authorization", jetonProf))
            .andExpect(status().isForbidden());
        mvc.perform(post("/api/cours/" + cours.getId() + "/qr-signature/verification").header("Authorization", jetonAdmin())
            .contentType(MediaType.APPLICATION_JSON).content("{\"passe\":\"x\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/cours/" + cours.getId() + "/qr-signature/verification")
            .contentType(MediaType.APPLICATION_JSON).content("{\"passe\":\"x\"}")).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- scan

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"jeton\":null}", "{\"jeton\":12}", "{\"jeton\":[\"a\"]}" })
    void unScanSansJetonTexteEstRefuseEn400(String corps) throws Exception {
        scanner(corps).andExpect(status().isBadRequest());
    }

    @Test
    void unJetonFalsifieOuMalFormeEstRefuseEn410() throws Exception {
        aliceDoitSigner();
        String jeton = jetonQr(alice);
        String falsifie = jeton.substring(0, jeton.length() - 1) + (jeton.endsWith("A") ? "B" : "A");

        scanner("{\"jeton\":\"" + falsifie + "\"}").andExpect(status().isGone())
            .andExpect(jsonPath("$.detail").isNotEmpty());
        scanner("{\"jeton\":\"qr-1-1\"}").andExpect(status().isGone());
    }

    // ---------------------------------------------------------------- vérification du laissez-passer

    @Test
    void leLaissezPasserNeSertQuALEleveEtAuCoursDuQr() throws Exception {
        aliceDoitSigner();
        String passe = passe(jetonQr(alice));

        // Bob qui récupère le lien d'Alice, ou Alice sur un autre cours : 410.
        verifier(bob, passe).andExpect(status().isGone());
        verifier(Long.MAX_VALUE, alice, "{\"passe\":\"" + passe + "\"}").andExpect(status().isGone());
        // Un jeton de QR n'est pas un laissez-passer.
        verifier(alice, jetonQr(alice)).andExpect(status().isGone());
    }

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"passe\":null}", "{\"passe\":5}" })
    void uneVerificationSansLaissezPasserTexteEstRefuseeEn400(String corps) throws Exception {
        aliceDoitSigner();
        verifier(cours.getId(), alice, corps).andExpect(status().isBadRequest());
    }

    @Test
    void leLaissezPasserNeSertPlusQuandLaFeuilleEstFermee() throws Exception {
        aliceDoitSigner();
        String passe = passe(jetonQr(alice));

        actionProf("fermeture").andExpect(status().isOk());

        verifier(alice, passe).andExpect(status().isConflict());
        assertThat(passe).isNotBlank();
    }
}
