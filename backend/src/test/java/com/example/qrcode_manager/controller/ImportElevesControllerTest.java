package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.service.ImportElevesService;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Import CSV d'une promo (POST /api/eleves/import), tout ou rien. Le format du fichier lui-même
 * est testé dans LecteurCsvElevesTest ; ici, ce qui dépend de la base et de l'API.
 */
class ImportElevesControllerTest extends AdministrationTestSupport {

    private ResultActions importer(Promotion promo, byte[] contenu) throws Exception {
        return mvc.perform(multipart("/api/eleves/import")
            .file(new MockMultipartFile("fichier", "eleves.csv", "text/csv", contenu))
            .param("promotionId", String.valueOf(promo.getId()))
            .header("Authorization", jetonAdmin()));
    }

    private ResultActions importer(Promotion promo, String csv) throws Exception {
        return importer(promo, csv.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void creeLesElevesDansLaPromoAvecUnMotDePasseProvisoireUtilisable() throws Exception {
        Promotion promo = promotion();
        String zoe = mailUnique();
        String hugo = mailUnique();

        MvcResult resultat = importer(promo, "Nom;Prénom;E-mail\r\nDurand;Zoé;" + zoe.toUpperCase() + "\r\nMartin;Hugo;" + hugo + "\r\n")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].prenom").value("Zoé"))
            .andExpect(jsonPath("$[0].mail").value(zoe))
            .andExpect(jsonPath("$[0].promotion.id").value(promo.getId()))
            .andReturn();

        List<String> motsDePasse = lire(resultat, "$[*].motDePasseProvisoire");
        assertThat(motsDePasse).hasSize(2).doesNotHaveDuplicates()
            .allSatisfy(m -> assertThat(m).matches("[a-km-zA-HJ-NP-Z2-9]{12}"));
        assertThat(eleves.countByPromotion_Id(promo.getId())).isEqualTo(2);
        Compte cree = comptes.findByMailIgnoreCase(zoe).orElseThrow();
        assertThat(cree.getRole()).isEqualTo("ETUDIANT");
        assertThat(cree.getPasswordHash()).doesNotContain(motsDePasse.get(0));
        assertThat(statutConnexion(zoe, motsDePasse.get(0))).isEqualTo(200);
    }

    @Test
    void litUnExportExcelWindowsSansAbimerLesAccents() throws Exception {
        Promotion promo = promotion();
        String mail = mailUnique();

        importer(promo, ("nom;prenom;mail\nLeroy;Chloé;" + mail + "\n").getBytes(Charset.forName("windows-1252")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$[0].prenom").value("Chloé"));
    }

    @Test
    void refuseToutLeFichierEtListeChaqueLigneACorriger() throws Exception {
        Promotion promo = promotion();
        Compte existant = compte("PROF");
        String valide = mailUnique();
        String double_ = mailUnique();

        importer(promo, "nom;prenom;mail\n"
                + "Valide;Ligne;" + valide + "\n"            // ligne 2 : correcte, mais ne doit pas être créée
                + ";Sans nom;pas-un-mail\n"                   // ligne 3
                + "Double;Un;" + double_ + "\n"               // ligne 4
                + "Double;Deux;" + double_.toUpperCase() + "\n" // ligne 5 : même mail, autre casse
                + "Existant;Compte;" + existant.getMail() + "\n") // ligne 6
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(jsonPath("$.title").value("Fichier refusé"))
            .andExpect(jsonPath("$.lignes[*].ligne").value(org.hamcrest.Matchers.contains(3, 5, 6)))
            .andExpect(jsonPath("$.lignes[0].message").value("Le mail n'est pas valide, le nom est vide."));

        assertThat(comptes.findByMailIgnoreCase(valide)).isEmpty();
        assertThat(comptes.findByMailIgnoreCase(double_)).isEmpty();
        assertThat(eleves.countByPromotion_Id(promo.getId())).isZero();
    }

    @Test
    void refuseUnEnTeteIncomplet() throws Exception {
        importer(promotion(), "nom;prenom\nDurand;Alice\n")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.lignes[0].ligne").value(1));
    }

    @Test
    void refusePlusDeCentEleves() throws Exception {
        StringBuilder csv = new StringBuilder("nom;prenom;mail\n");
        for (int i = 0; i <= ImportElevesService.MAX_ELEVES; i++) {
            csv.append("Nom;Prenom;").append(mailUnique()).append('\n');
        }

        importer(promotion(), csv.toString())
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.lignes.length()").value(1));
    }

    @Test
    void refuseUnFichierVide() throws Exception {
        importer(promotion(), new byte[0])
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Le fichier est vide."));
    }

    /** Un mail déjà pris avec une autre casse en base est bien détecté avant toute création. */
    @Test
    void detecteUnMailDejaPrisMemeAvecUneAutreCasse() throws Exception {
        Compte existant = compte("PROF");
        String enBase = "Test-" + unique() + "@Ecole.FR";
        jdbc.update("update compte set mail = ? where id = ?", enBase, existant.getId());

        importer(promotion(), "nom;prenom;mail\nDurand;Alice;" + enBase.toLowerCase() + "\n")
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.lignes[0].ligne").value(2))
            .andExpect(jsonPath("$.lignes[0].message").value(org.hamcrest.Matchers.containsString("déjà utilisé")));
    }

    @Test
    void refuseUnePromoInconnue() throws Exception {
        String mail = mailUnique();

        mvc.perform(multipart("/api/eleves/import")
                .file(new MockMultipartFile("fichier", "eleves.csv", "text/csv",
                    ("nom;prenom;mail\nA;B;" + mail).getBytes(StandardCharsets.UTF_8)))
                .param("promotionId", String.valueOf(Long.MAX_VALUE))
                .header("Authorization", jetonAdmin()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Promotion inconnue."));
        assertThat(comptes.findByMailIgnoreCase(mail)).isEmpty();
    }

    @Test
    void refuseUneRequeteSansFichierOuSansPromo() throws Exception {
        String admin = jetonAdmin();
        mvc.perform(multipart("/api/eleves/import").param("promotionId", "1").header("Authorization", admin))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        mvc.perform(multipart("/api/eleves/import")
                .file(new MockMultipartFile("fichier", "eleves.csv", "text/csv", "nom;prenom;mail\n".getBytes(StandardCharsets.UTF_8)))
                .header("Authorization", admin))
            .andExpect(status().isBadRequest());
    }
}
