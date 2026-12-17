package com.example.qrcode_manager.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Cours;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Prof;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.entity.Salle;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Promos, salles, formateurs et élèves gérés par l'administration (ADR 0012). */
class AdministrationControllerTest extends AdministrationTestSupport {

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder requete, String jeton, String corps) {
        return requete.header("Authorization", jeton).contentType(MediaType.APPLICATION_JSON).content(corps);
    }

    private static String corpsPromo(String nom, Long salleId) {
        return "{\"nom\":\"" + nom + "\",\"salleId\":" + salleId + "}";
    }

    private static String corpsPersonne(String nom, String mail, String motDePasse) {
        return "{\"nom\":\"" + nom + "\",\"prenom\":\"Jeanne\",\"mail\":\"" + mail + "\",\"motDePasse\":"
            + (motDePasse == null ? "null" : "\"" + motDePasse + "\"");
    }

    private static String corpsProf(String nom, String mail, String motDePasse) {
        return corpsPersonne(nom, mail, motDePasse) + "}";
    }

    private static String corpsEleve(String nom, String mail, String motDePasse, Long promotionId) {
        return corpsPersonne(nom, mail, motDePasse) + ",\"promotionId\":" + promotionId + "}";
    }

    // ================================================================ droits

    @Nested
    class Droits {

        @Test
        void lesRoutesDAdministrationRefusentSansJeton() throws Exception {
            mvc.perform(get("/api/profs")).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/eleves")).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/promotions")).andExpect(status().isUnauthorized());
            mvc.perform(post("/api/salles").contentType(MediaType.APPLICATION_JSON).content("{\"numero\":1}"))
                .andExpect(status().isUnauthorized());
        }

        /** Les droits sont vérifiés par le back : un guard Angular contourné ne donne accès à rien. */
        @ParameterizedTest
        @ValueSource(strings = {"PROF", "ETUDIANT"})
        void seulLAdministrateurPeutGererLesComptesEtLesReferentiels(String role) throws Exception {
            String jeton = jeton(compte(role));
            Promotion promo = promotion();
            Salle salle = salle();
            Eleve eleve = eleve(promo);
            Prof prof = prof();
            String nomPromo = "Promo interdite " + unique();
            String mail = mailUnique();

            List<RequestBuilder> requetes = List.of(
                get("/api/profs").header("Authorization", jeton),
                get("/api/eleves").header("Authorization", jeton),
                json(post("/api/promotions"), jeton, corpsPromo(nomPromo, null)),
                json(put("/api/promotions/" + promo.getId()), jeton, corpsPromo(nomPromo, null)),
                delete("/api/promotions/" + promo.getId()).header("Authorization", jeton),
                json(post("/api/salles"), jeton, "{\"numero\":" + numeroSalleUnique() + "}"),
                json(put("/api/salles/" + salle.getId()), jeton, "{\"numero\":" + numeroSalleUnique() + "}"),
                delete("/api/salles/" + salle.getId()).header("Authorization", jeton),
                json(post("/api/profs"), jeton, corpsProf("Pirate", mail, MOT_DE_PASSE)),
                json(put("/api/profs/" + prof.getCompte().getId()), jeton, corpsProf("Pirate", mail, MOT_DE_PASSE)),
                delete("/api/profs/" + prof.getCompte().getId()).header("Authorization", jeton),
                json(post("/api/eleves"), jeton, corpsEleve("Pirate", mail, MOT_DE_PASSE, promo.getId())),
                json(put("/api/eleves/" + eleve.getCompte().getId()), jeton, corpsEleve("Pirate", mail, MOT_DE_PASSE, promo.getId())),
                delete("/api/eleves/" + eleve.getCompte().getId()).header("Authorization", jeton),
                multipart("/api/eleves/import")
                    .file(new MockMultipartFile("fichier", "eleves.csv", "text/csv",
                        ("nom;prenom;mail\nPirate;Jeanne;" + mail).getBytes(StandardCharsets.UTF_8)))
                    .param("promotionId", String.valueOf(promo.getId()))
                    .header("Authorization", jeton));

            for (RequestBuilder requete : requetes) {
                mvc.perform(requete)
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
            }
            relireDepuisLaBase();
            assertThat(comptes.findByMailIgnoreCase(mail)).isEmpty();
            assertThat(promotions.existsByNomIgnoreCase(nomPromo)).isFalse();
            assertThat(promotions.findById(promo.getId())).isPresent();
            assertThat(salles.findById(salle.getId())).isPresent();
            assertThat(profs.findById(prof.getId())).isPresent();
            assertThat(eleves.findById(eleve.getId())).isPresent();
        }

        @ParameterizedTest
        @ValueSource(strings = {"PROF", "ETUDIANT"})
        void toutCompteConnecteLitLesPromosEtLesSalles(String role) throws Exception {
            String jeton = jeton(compte(role));

            mvc.perform(get("/api/promotions").header("Authorization", jeton)).andExpect(status().isOk());
            mvc.perform(get("/api/salles").header("Authorization", jeton)).andExpect(status().isOk());
        }
    }

    // ================================================================ promos

    @Nested
    class Promotions {

        @Test
        void creeUnePromoAvecSaSalleAttitree() throws Exception {
            Salle salle = salle();
            String nom = "B3 Dev " + unique();

            mvc.perform(json(post("/api/promotions"), jetonAdmin(), corpsPromo("  " + nom + " ", salle.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.nom").value(nom))
                .andExpect(jsonPath("$.salle.id").value(salle.getId()))
                .andExpect(jsonPath("$.salle.numero").value(salle.getNumero()))
                .andExpect(jsonPath("$.nombreEleves").value(0));
        }

        @Test
        void creeUnePromoSansSalleAttitree() throws Exception {
            mvc.perform(json(post("/api/promotions"), jetonAdmin(), corpsPromo("Promo " + unique(), null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.salle").isEmpty());
        }

        @Test
        void refuseUnNomDejaPrisSansTenirCompteDeLaCasse() throws Exception {
            Promotion existante = promotion();

            mvc.perform(json(post("/api/promotions"), jetonAdmin(), corpsPromo(existante.getNom().toUpperCase(), null)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("déjà")));
        }

        @Test
        void refuseUnNomVideAvecLeDetailDuChamp() throws Exception {
            mvc.perform(json(post("/api/promotions"), jetonAdmin(), corpsPromo("   ", null)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Données invalides"))
                .andExpect(jsonPath("$.champs.nom").isNotEmpty());
        }

        @Test
        void refuseUneSalleAttitreeInconnue() throws Exception {
            mvc.perform(json(post("/api/promotions"), jetonAdmin(), corpsPromo("Promo " + unique(), Long.MAX_VALUE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Salle inconnue."));
        }

        @Test
        void renommeEtChangeLaSalleAttitreeDUnePromo() throws Exception {
            Promotion promo = promotion(salle());
            eleve(promo);
            String nouveauNom = "Renommée " + unique();

            mvc.perform(json(put("/api/promotions/" + promo.getId()), jetonAdmin(), corpsPromo(nouveauNom, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value(nouveauNom))
                .andExpect(jsonPath("$.salle").isEmpty())
                .andExpect(jsonPath("$.nombreEleves").value(1));
        }

        @Test
        void accepteDeGarderLeMemeNomEnChangeantSaCasse() throws Exception {
            Promotion promo = promotion();

            mvc.perform(json(put("/api/promotions/" + promo.getId()), jetonAdmin(), corpsPromo(promo.getNom().toLowerCase(), null)))
                .andExpect(status().isOk());
        }

        @Test
        void refuseDeRenommerUnePromoAvecLeNomDUneAutre() throws Exception {
            Promotion promo = promotion();
            Promotion autre = promotion();

            mvc.perform(json(put("/api/promotions/" + promo.getId()), jetonAdmin(), corpsPromo(autre.getNom(), null)))
                .andExpect(status().isConflict());
        }

        @Test
        void listeLesPromosDansLOrdreAlphabetiqueFrancaisAvecLeurEffectif() throws Exception {
            String suffixe = unique();
            Promotion zebre = promotions.save(nommee("Zèbre " + suffixe));
            Promotion eclair = promotions.save(nommee("Éclair " + suffixe));
            Promotion abricot = promotions.save(nommee("abricot " + suffixe));
            eleve(eclair);
            eleve(eclair);

            MvcResult resultat = mvc.perform(get("/api/promotions").header("Authorization", jetonAdmin()))
                .andExpect(status().isOk()).andReturn();

            List<String> noms = lire(resultat, "$[?(@.nom =~ /.* " + suffixe + "/)].nom");
            assertThat(noms).containsExactly(abricot.getNom(), eclair.getNom(), zebre.getNom());
            List<Integer> effectif = lire(resultat, "$[?(@.id == " + eclair.getId() + ")].nombreEleves");
            assertThat(effectif).containsExactly(2);
        }

        private Promotion nommee(String nom) {
            Promotion p = new Promotion();
            p.setNom(nom);
            return p;
        }

        @Test
        void supprimeUnePromoVide() throws Exception {
            Promotion promo = promotion();

            mvc.perform(delete("/api/promotions/" + promo.getId()).header("Authorization", jetonAdmin()))
                .andExpect(status().isNoContent());

            relireDepuisLaBase();
            assertThat(promotions.findById(promo.getId())).isEmpty();
        }

        @Test
        void refuseDeSupprimerUnePromoQuiADesEleves() throws Exception {
            Promotion promo = promotion();
            eleve(promo);

            mvc.perform(delete("/api/promotions/" + promo.getId()).header("Authorization", jetonAdmin()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("élèves")));
            assertThat(promotions.findById(promo.getId())).isPresent();
        }

        @Test
        void refuseDeSupprimerUnePromoQuiADesCours() throws Exception {
            Promotion promo = promotion();
            cours(prof(), promo, salle());

            mvc.perform(delete("/api/promotions/" + promo.getId()).header("Authorization", jetonAdmin()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("cours")));
        }

        @Test
        void unePromoInconnueRenvoie404() throws Exception {
            String admin = jetonAdmin();
            mvc.perform(json(put("/api/promotions/" + Long.MAX_VALUE), admin, corpsPromo("X " + unique(), null)))
                .andExpect(status().isNotFound());
            mvc.perform(delete("/api/promotions/" + Long.MAX_VALUE).header("Authorization", admin))
                .andExpect(status().isNotFound());
        }
    }

    // ================================================================ salles

    @Nested
    class Salles {

        @Test
        void creeUneSalleEtLaListeParNumero() throws Exception {
            int numero = numeroSalleUnique();
            String admin = jetonAdmin();

            mvc.perform(json(post("/api/salles"), admin, "{\"numero\":" + numero + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.numero").value(numero));

            MvcResult liste = mvc.perform(get("/api/salles").header("Authorization", admin)).andReturn();
            List<Integer> numeros = lire(liste, "$[*].numero");
            assertThat(numeros).contains(numero).isSorted();
        }

        @Test
        void refuseUnNumeroDejaPris() throws Exception {
            Salle salle = salle();

            mvc.perform(json(post("/api/salles"), jetonAdmin(), "{\"numero\":" + salle.getNumero() + "}"))
                .andExpect(status().isConflict());
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "-1", "100000", "null", "\"deux\"", "12.5"})
        void refuseUnNumeroInvalide(String numero) throws Exception {
            mvc.perform(json(post("/api/salles"), jetonAdmin(), "{\"numero\":" + numero + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        }

        @Test
        void changeLeNumeroDUneSalleMaisPasPourCeluiDUneAutre() throws Exception {
            Salle salle = salle();
            Salle autre = salle();
            int nouveau = numeroSalleUnique();
            String admin = jetonAdmin();

            mvc.perform(json(put("/api/salles/" + salle.getId()), admin, "{\"numero\":" + autre.getNumero() + "}"))
                .andExpect(status().isConflict());
            mvc.perform(json(put("/api/salles/" + salle.getId()), admin, "{\"numero\":" + nouveau + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.numero").value(nouveau));
        }

        @Test
        void refuseDeSupprimerUneSalleOuDesCoursOntLieu() throws Exception {
            Salle salle = salle();
            cours(prof(), promotion(), salle);

            mvc.perform(delete("/api/salles/" + salle.getId()).header("Authorization", jetonAdmin()))
                .andExpect(status().isConflict());
            assertThat(salles.findById(salle.getId())).isPresent();
        }

        @Test
        void supprimerUneSalleAttitreeLaRetireDeLaPromoSansSupprimerLaPromo() throws Exception {
            Salle salle = salle();
            Promotion promo = promotion(salle);
            relireDepuisLaBase();

            mvc.perform(delete("/api/salles/" + salle.getId()).header("Authorization", jetonAdmin()))
                .andExpect(status().isNoContent());

            relireDepuisLaBase();
            assertThat(promotions.findById(promo.getId())).get().extracting(Promotion::getSalle).isNull();
        }
    }

    // ================================================================ formateurs

    @Nested
    class Formateurs {

        @Test
        void creeUnFormateurQuiPeutSeConnecterSansJamaisRenvoyerSonMotDePasse() throws Exception {
            String mail = mailUnique();

            MvcResult resultat = mvc.perform(json(post("/api/profs"), jetonAdmin(), corpsProf("Martin", mail.toUpperCase(), MOT_DE_PASSE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nom").value("Martin"))
                .andExpect(jsonPath("$.mail").value(mail))
                .andReturn();

            assertThat(AdministrationTestSupport.<Map<String, Object>>lire(resultat, "$"))
                .containsOnlyKeys("id", "nom", "prenom", "mail");
            Compte cree = comptes.findByMailIgnoreCase(mail).orElseThrow();
            assertThat(cree.getRole()).isEqualTo("PROF");
            assertThat(cree.getPasswordHash()).startsWith("$2").isNotEqualTo(MOT_DE_PASSE);
            assertThat(AdministrationTestSupport.<Integer>lire(resultat, "$.id")).isEqualTo(cree.getId().intValue());
            assertThat(profs.findByCompte_Id(cree.getId())).isPresent();
            assertThat(statutConnexion(mail, MOT_DE_PASSE)).isEqualTo(200);
        }

        @Test
        void refuseUnMailDejaPrisSansCreerDeCompte() throws Exception {
            Compte existant = compte("ETUDIANT");
            String admin = jetonAdmin();
            long avant = comptes.count();

            mvc.perform(json(post("/api/profs"), admin, corpsProf("Martin", existant.getMail().toUpperCase(), MOT_DE_PASSE)))
                .andExpect(status().isConflict());

            assertThat(comptes.count()).isEqualTo(avant);
        }

        @ParameterizedTest
        @ValueSource(strings = {"court", ""})
        void refuseUnMotDePasseTropCourt(String motDePasse) throws Exception {
            mvc.perform(json(post("/api/profs"), jetonAdmin(), corpsProf("Martin", mailUnique(), motDePasse)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs.motDePasse").isNotEmpty());
        }

        @Test
        void refuseUnMailInvalide() throws Exception {
            mvc.perform(json(post("/api/profs"), jetonAdmin(), corpsProf("Martin", "pas-un-mail", MOT_DE_PASSE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs.mail").isNotEmpty());
        }

        @Test
        void modifierSansMotDePasseGardeLAncien() throws Exception {
            Prof prof = prof();
            String nouveauMail = mailUnique();

            mvc.perform(json(put("/api/profs/" + prof.getCompte().getId()), jetonAdmin(), corpsProf("Dupont", nouveauMail, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Dupont"))
                .andExpect(jsonPath("$.mail").value(nouveauMail));

            assertThat(statutConnexion(nouveauMail, MOT_DE_PASSE)).isEqualTo(200);
        }

        @Test
        void modifierAvecUnMotDePasseLeRemplace() throws Exception {
            Prof prof = prof();
            String mail = prof.getCompte().getMail();

            mvc.perform(json(put("/api/profs/" + prof.getCompte().getId()), jetonAdmin(), corpsProf("Test", mail, "nouveau-mot-de-passe")))
                .andExpect(status().isOk());

            assertThat(statutConnexion(mail, "nouveau-mot-de-passe")).isEqualTo(200);
            assertThat(statutConnexion(mail, MOT_DE_PASSE)).isEqualTo(401);
        }

        @Test
        void refuseDePrendreLeMailDUnAutreCompte() throws Exception {
            Prof prof = prof();
            Compte autre = compte("ADMIN");

            mvc.perform(json(put("/api/profs/" + prof.getCompte().getId()), jetonAdmin(), corpsProf("Test", autre.getMail(), null)))
                .andExpect(status().isConflict());
        }

        /** /profs/{id} ne doit pas permettre de modifier ou supprimer un compte qui n'est pas celui d'un formateur. */
        @Test
        void unCompteQuiNEstPasUnFormateurEstIntrouvable() throws Exception {
            Compte admin = compte("ADMIN");
            Eleve eleve = eleve(promotion());
            String jeton = jetonAdmin();

            mvc.perform(json(put("/api/profs/" + eleve.getCompte().getId()), jeton, corpsProf("Pirate", mailUnique(), null)))
                .andExpect(status().isNotFound());
            mvc.perform(delete("/api/profs/" + admin.getId()).header("Authorization", jeton))
                .andExpect(status().isNotFound());
            assertThat(comptes.findById(admin.getId())).isPresent();
        }

        @Test
        void supprimeUnFormateurSansCoursEtSonJetonNeSertPlus() throws Exception {
            Prof prof = prof();
            String jetonDuProf = jeton(prof.getCompte());

            mvc.perform(delete("/api/profs/" + prof.getCompte().getId()).header("Authorization", jetonAdmin()))
                .andExpect(status().isNoContent());

            relireDepuisLaBase();
            assertThat(profs.findById(prof.getId())).isEmpty();
            assertThat(comptes.findById(prof.getCompte().getId())).isEmpty();
            mvc.perform(get("/api/auth/me").header("Authorization", jetonDuProf)).andExpect(status().isUnauthorized());
        }

        @Test
        void refuseDeSupprimerUnFormateurQuiADesCours() throws Exception {
            Prof prof = prof();
            cours(prof, promotion(), salle());

            mvc.perform(delete("/api/profs/" + prof.getCompte().getId()).header("Authorization", jetonAdmin()))
                .andExpect(status().isConflict());
            assertThat(comptes.findById(prof.getCompte().getId())).isPresent();
        }

        @Test
        void listeLesFormateursParNomAvecLIdDeLeurCompte() throws Exception {
            Prof prof = prof();

            MvcResult resultat = mvc.perform(get("/api/profs").header("Authorization", jetonAdmin()))
                .andExpect(status().isOk()).andReturn();

            List<String> mails = lire(resultat, "$[?(@.id == " + prof.getCompte().getId() + ")].mail");
            assertThat(mails).containsExactly(prof.getCompte().getMail());
            List<Map<String, Object>> tous = lire(resultat, "$");
            assertThat(tous).allSatisfy(p -> assertThat(p).containsOnlyKeys("id", "nom", "prenom", "mail"));
        }
    }

    // ================================================================ élèves

    @Nested
    class Eleves {

        @Test
        void creeUnEleveDansUnePromoQuiLaVoitEnSeConnectant() throws Exception {
            Promotion promo = promotion();
            String mail = mailUnique();

            MvcResult resultat = mvc.perform(json(post("/api/eleves"), jetonAdmin(), corpsEleve("Durand", mail, MOT_DE_PASSE, promo.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.promotion.id").value(promo.getId()))
                .andExpect(jsonPath("$.promotion.nom").value(promo.getNom()))
                .andReturn();

            assertThat(AdministrationTestSupport.<Map<String, Object>>lire(resultat, "$"))
                .containsOnlyKeys("id", "nom", "prenom", "mail", "promotion");
            Compte cree = comptes.findByMailIgnoreCase(mail).orElseThrow();
            assertThat(cree.getRole()).isEqualTo("ETUDIANT");
            mvc.perform(get("/api/auth/me").header("Authorization", jeton(cree)))
                .andExpect(jsonPath("$.promotion.id").value(promo.getId()));
        }

        @Test
        void refuseUnePromoInconnueSansCreerDeCompte() throws Exception {
            String mail = mailUnique();

            mvc.perform(json(post("/api/eleves"), jetonAdmin(), corpsEleve("Durand", mail, MOT_DE_PASSE, Long.MAX_VALUE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Promotion inconnue."));
            assertThat(comptes.findByMailIgnoreCase(mail)).isEmpty();
        }

        @Test
        void refuseUnEleveSansPromo() throws Exception {
            mvc.perform(json(post("/api/eleves"), jetonAdmin(), corpsEleve("Durand", mailUnique(), MOT_DE_PASSE, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs.promotionId").isNotEmpty());
        }

        @Test
        void filtreLesElevesParPromo() throws Exception {
            Promotion promo = promotion();
            Eleve dedans = eleve(promo);
            eleve(promotion());

            mvc.perform(get("/api/eleves").param("promotionId", String.valueOf(promo.getId())).header("Authorization", jetonAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(dedans.getCompte().getId()));
        }

        @Test
        void changeUnEleveDePromo() throws Exception {
            Eleve eleve = eleve(promotion());
            Promotion nouvelle = promotion();
            String admin = jetonAdmin();

            mvc.perform(json(put("/api/eleves/" + eleve.getCompte().getId()), admin,
                    corpsEleve("Durand", eleve.getCompte().getMail(), null, nouvelle.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.promotion.id").value(nouvelle.getId()));

            mvc.perform(get("/api/eleves").param("promotionId", String.valueOf(nouvelle.getId())).header("Authorization", admin))
                .andExpect(jsonPath("$[0].id").value(eleve.getCompte().getId()));
        }

        @Test
        void unCompteQuiNEstPasUnEleveEstIntrouvable() throws Exception {
            Prof prof = prof();

            mvc.perform(json(put("/api/eleves/" + prof.getCompte().getId()), jetonAdmin(),
                    corpsEleve("Pirate", mailUnique(), null, promotion().getId())))
                .andExpect(status().isNotFound());
        }

        @Test
        void supprimeUnEleveSansHistoriqueAvecSonCompte() throws Exception {
            Eleve eleve = eleve(promotion());

            mvc.perform(delete("/api/eleves/" + eleve.getCompte().getId()).header("Authorization", jetonAdmin()))
                .andExpect(status().isNoContent());

            relireDepuisLaBase();
            assertThat(eleves.findById(eleve.getId())).isEmpty();
            assertThat(comptes.findById(eleve.getCompte().getId())).isEmpty();
        }

        /** La preuve de présence d'un cours passé ne doit pas disparaître avec l'élève. */
        @Test
        void refuseDeSupprimerUnEleveQuiFigureSurUneFeuilleDEmargement() throws Exception {
            Promotion promo = promotion();
            Eleve eleve = eleve(promo);
            Cours c = cours(prof(), promo, salle());
            inscrireSurUneFeuille(eleve, c);

            mvc.perform(delete("/api/eleves/" + eleve.getCompte().getId()).header("Authorization", jetonAdmin()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("feuille d'émargement")));
            assertThat(comptes.findById(eleve.getCompte().getId())).isPresent();
        }
    }

    // ================================================================ cas limites (relecture du 2026-12-16)

    @Nested
    class CasLimites {

        @Test
        void refuseUnePromoDonneeEnNombreDecimal() throws Exception {
            mvc.perform(json(post("/api/eleves"), jetonAdmin(),
                    "{\"nom\":\"D\",\"prenom\":\"A\",\"mail\":\"" + mailUnique() + "\",\"motDePasse\":\"" + MOT_DE_PASSE
                        + "\",\"promotionId\":" + promotion().getId() + ".9}"))
                .andExpect(status().isBadRequest());
        }

        /** BCrypt n'utilise que 72 octets : 40 « é » (80 octets) sont refusés, sans créer ni modifier de compte. */
        @Test
        void refuseUnMotDePasseDePlusDe72Octets() throws Exception {
            String trop = "é".repeat(40);
            String mail = mailUnique();
            String admin = jetonAdmin();
            Prof prof = prof();
            String hacheAvant = prof.getCompte().getPasswordHash();

            mvc.perform(json(post("/api/profs"), admin, corpsProf("Martin", mail, trop)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Le mot de passe est trop long."));
            mvc.perform(json(post("/api/eleves"), admin, corpsEleve("Martin", mail, trop, promotion().getId())))
                .andExpect(status().isBadRequest());
            mvc.perform(json(put("/api/profs/" + prof.getCompte().getId()), admin, corpsProf("Test", prof.getCompte().getMail(), trop)))
                .andExpect(status().isBadRequest());

            relireDepuisLaBase();
            assertThat(comptes.findByMailIgnoreCase(mail)).isEmpty();
            assertThat(comptes.findById(prof.getCompte().getId())).get()
                .extracting(Compte::getPasswordHash).isEqualTo(hacheAvant);
        }

        @Test
        void listeLesFormateursEtLesElevesDansLOrdreAlphabetiqueFrancais() throws Exception {
            String suffixe = unique();
            Promotion promo = promotion();
            for (String nom : List.of("Zèbre", "Élodie", "abricot")) {
                Prof p = prof();
                p.getCompte().setNom(nom + suffixe);
                Eleve e = eleve(promo);
                e.getCompte().setNom(nom + suffixe);
            }
            relireDepuisLaBase();
            String admin = jetonAdmin();
            List<String> attendu = List.of("abricot" + suffixe, "Élodie" + suffixe, "Zèbre" + suffixe);

            MvcResult profs = mvc.perform(get("/api/profs").header("Authorization", admin)).andReturn();
            MvcResult elevesDeLaPromo = mvc.perform(get("/api/eleves").param("promotionId", String.valueOf(promo.getId()))
                .header("Authorization", admin)).andReturn();

            List<String> nomsProfs = lire(profs, "$[?(@.nom =~ /.*" + suffixe + "/)].nom");
            List<String> nomsEleves = lire(elevesDeLaPromo, "$[*].nom");
            assertThat(nomsProfs).containsExactlyElementsOf(attendu);
            assertThat(nomsEleves).containsExactlyElementsOf(attendu);
        }

        /**
         * ADR 0007 : la feuille d'un cours garde la liste des élèves attendus à son ouverture. Changer un élève
         * de promo ne le retire pas d'une feuille déjà ouverte, et il figure sur celles de sa nouvelle promo.
         */
        @Test
        void changerDePromoNeModifiePasUneFeuilleDejaOuverte() throws Exception {
            Prof prof = prof();
            Promotion a = promotion();
            Promotion b = promotion();
            Eleve eleve = eleve(a);
            Cours coursA = cours(prof, a, salle());
            Cours coursB = cours(prof, b, salle());
            String jetonProf = jeton(prof.getCompte());
            mvc.perform(post("/api/cours/" + coursA.getId() + "/ouverture").header("Authorization", jetonProf))
                .andExpect(status().isOk());

            mvc.perform(json(put("/api/eleves/" + eleve.getCompte().getId()), jetonAdmin(),
                    corpsEleve("Durand", eleve.getCompte().getMail(), null, b.getId())))
                .andExpect(status().isOk());

            // L'élève est désigné par l'id de son compte sur la feuille (LigneEmargement.etudiant.id).
            Integer idCompte = eleve.getCompte().getId().intValue();
            mvc.perform(get("/api/cours/" + coursA.getId() + "/emargements").header("Authorization", jetonProf))
                .andExpect(jsonPath("$[*].etudiant.id").value(org.hamcrest.Matchers.contains(idCompte)));
            mvc.perform(post("/api/cours/" + coursB.getId() + "/ouverture").header("Authorization", jetonProf))
                .andExpect(status().isOk());
            mvc.perform(get("/api/cours/" + coursB.getId() + "/emargements").header("Authorization", jetonProf))
                .andExpect(jsonPath("$[*].etudiant.id").value(org.hamcrest.Matchers.contains(idCompte)));
        }

        /** Un compte ADMIN qui aurait une fiche formateur ou élève par erreur ne doit pas être modifiable par ces routes. */
        @Test
        void neModifiePasUnCompteAdminMemeAvecUneFicheIncoherente() throws Exception {
            Compte autreAdmin = compte("ADMIN");
            jdbc.update("insert into prof (compte) values (?)", autreAdmin.getId());
            jdbc.update("insert into eleve (compte, promotion) values (?, ?)", autreAdmin.getId(), promotion().getId());
            String jeton = jetonAdmin();

            mvc.perform(json(put("/api/profs/" + autreAdmin.getId()), jeton, corpsProf("Pirate", autreAdmin.getMail(), "nouveau-mdp-1")))
                .andExpect(status().isNotFound());
            mvc.perform(json(put("/api/eleves/" + autreAdmin.getId()), jeton,
                    corpsEleve("Pirate", autreAdmin.getMail(), "nouveau-mdp-1", promotion().getId())))
                .andExpect(status().isNotFound());
        }

        @Test
        void lesEcrituresEtLImportRefusentSansJeton() throws Exception {
            mvc.perform(put("/api/profs/1").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
            mvc.perform(delete("/api/eleves/1")).andExpect(status().isUnauthorized());
            mvc.perform(multipart("/api/eleves/import").param("promotionId", "1")).andExpect(status().isUnauthorized());
        }
    }
}
