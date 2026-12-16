package com.example.qrcode_manager.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.qrcode_manager.service.LecteurCsvEleves.ErreurLigne;
import com.example.qrcode_manager.service.LecteurCsvEleves.LigneEleve;
import com.example.qrcode_manager.service.LecteurCsvEleves.Resultat;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** Lecture du CSV d'import, sans base ni contexte Spring : formats réellement produits par les tableurs. */
class LecteurCsvElevesTest {

    private static final int MAX = 100;

    private static Resultat lire(String texte) {
        return LecteurCsvEleves.lire(texte.getBytes(StandardCharsets.UTF_8), MAX);
    }

    @Test
    void litUnExportExcelEnFrancaisAvecBomEtEnTeteAccentuee() {
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] corps = "Nom;Prénom;E-mail\r\nDurand;Zoé;zoe@ecole.fr\r\n".getBytes(StandardCharsets.UTF_8);
        byte[] contenu = new byte[bom.length + corps.length];
        System.arraycopy(bom, 0, contenu, 0, bom.length);
        System.arraycopy(corps, 0, contenu, bom.length, corps.length);

        Resultat resultat = LecteurCsvEleves.lire(contenu, MAX);

        assertThat(resultat.erreurs()).isEmpty();
        assertThat(resultat.lignes()).containsExactly(new LigneEleve(2, "Durand", "Zoé", "zoe@ecole.fr"));
    }

    @Test
    void litUnFichierWindows1252SansAbimerLesAccents() {
        byte[] contenu = "nom;prenom;mail\nLeroy;Chloé;chloe@ecole.fr\n".getBytes(Charset.forName("windows-1252"));

        Resultat resultat = LecteurCsvEleves.lire(contenu, MAX);

        assertThat(resultat.lignes()).extracting(LigneEleve::prenom).containsExactly("Chloé");
    }

    @Test
    void accepteLesColonnesDansNImporteQuelOrdreEtIgnoreLesAutres() {
        Resultat resultat = lire("Courriel;Classe;prenom;NOM\nbob@ecole.fr;B3;Bob;Petit\n");

        assertThat(resultat.lignes()).containsExactly(new LigneEleve(2, "Petit", "Bob", "bob@ecole.fr"));
    }

    @Test
    void litLaVirguleEtLesChampsEntreGuillemets() {
        Resultat resultat = lire("nom,prenom,mail\n\"Dupont, dit \"\"le grand\"\"\",Jean,jean@ecole.fr\n");

        assertThat(resultat.lignes()).extracting(LigneEleve::nom).containsExactly("Dupont, dit \"le grand\"");
    }

    @Test
    void ignoreLesLignesVidesEtGardeLesNumerosDuFichier() {
        Resultat resultat = lire("\nnom;prenom;mail\nA;B;a@ecole.fr\n\n;;\nC;D;c@ecole.fr\n");

        assertThat(resultat.lignes()).extracting(LigneEleve::ligne).containsExactly(3, 6);
    }

    @Test
    void retireLesEspacesAutourDesChamps() {
        Resultat resultat = lire("nom ; prenom ; mail\n  Durand ;  Alice ; alice@ecole.fr  \n");

        assertThat(resultat.lignes()).containsExactly(new LigneEleve(2, "Durand", "Alice", "alice@ecole.fr"));
    }

    @Test
    void accepteLesFinsDeLigneEnRetourChariotSeul() {
        assertThat(lire("nom;prenom;mail\rA;B;a@ecole.fr\rC;D;c@ecole.fr").lignes()).hasSize(2);
    }

    @Test
    void laisseUneColonneManquanteVidePourQueLaValidationLaSignale() {
        assertThat(lire("nom;prenom;mail\nDurand;Alice\n").lignes())
            .containsExactly(new LigneEleve(2, "Durand", "Alice", ""));
    }

    @Test
    void refuseUnEnTeteSansLaColonneMail() {
        assertThat(lire("nom;prenom\nDurand;Alice\n").erreurs())
            .containsExactly(new ErreurLigne(1, LecteurCsvEleves.ENTETE_ATTENDUE));
    }

    @Test
    void refuseUnEnTeteOuUneColonneApparaitDeuxFois() {
        assertThat(lire("nom;prenom;mail;email\nA;B;a@ecole.fr;b@ecole.fr\n").erreurs())
            .extracting(ErreurLigne::ligne).containsExactly(1);
    }

    @Test
    void refuseUnFichierSansEleveOuVide() {
        assertThat(lire("nom;prenom;mail\n\n").erreurs()).hasSize(1);
        assertThat(lire("").erreurs()).hasSize(1);
        assertThat(lire("\n  \n").erreurs()).hasSize(1);
    }

    @Test
    void signaleUnGuillemetNonRefermeSurSaLigneEtNeRendAucuneLigne() {
        Resultat resultat = lire("nom;prenom;mail\nA;B;a@ecole.fr\n\"Durand;Alice;alice@ecole.fr\n");

        assertThat(resultat.lignes()).isEmpty();
        assertThat(resultat.erreurs()).containsExactly(new ErreurLigne(3, "Guillemet non refermé."));
    }

    @Test
    void refuseLeFichierEntierAuDelaDuNombreMaximumDEleves() {
        StringBuilder csv = new StringBuilder("nom;prenom;mail\n");
        for (int i = 0; i <= MAX; i++) {
            csv.append("Nom;Prenom;eleve").append(i).append("@ecole.fr\n");
        }

        Resultat resultat = lire(csv.toString());

        assertThat(resultat.lignes()).isEmpty();
        assertThat(resultat.erreurs()).singleElement()
            .satisfies(e -> assertThat(e.message()).contains(String.valueOf(MAX)));
    }

    /** Erreurs courantes d'une personne non technicienne : le classeur Excel lui-même, ou l'export « Texte Unicode ». */
    @Test
    void refuseUnClasseurXlsxOuUnExportUtf16AvecUneErreurSurLEnTete() {
        byte[] xlsx = {'P', 'K', 3, 4, 20, 0, 6, 0, 8, 0, 0, 0, 33, 0, (byte) 0xA1, 0x52};
        byte[] utf16 = ("\uFEFFnom\tprenom\tmail\nDurand\tAlice\ta@ecole.fr").getBytes(StandardCharsets.UTF_16LE);

        assertThat(LecteurCsvEleves.lire(xlsx, MAX).erreurs())
            .containsExactly(new ErreurLigne(1, LecteurCsvEleves.ENTETE_ATTENDUE));
        assertThat(LecteurCsvEleves.lire(utf16, MAX).erreurs())
            .extracting(ErreurLigne::ligne).containsExactly(1);
    }

    @Test
    void arreteLaLectureAuDelaDUnNombreMaximumDErreurs() {
        String csv = "nom;prenom;mail\n" + "\"\n".repeat(10_000);

        Resultat resultat = lire(csv);

        assertThat(resultat.lignes()).isEmpty();
        assertThat(resultat.erreurs()).hasSize(LecteurCsvEleves.MAX_ERREURS + 1);
        assertThat(resultat.erreurs().getLast().message()).contains("Trop d'erreurs");
    }

    @Test
    void accepteExactementLeNombreMaximumDEleves() {
        StringBuilder csv = new StringBuilder("nom;prenom;mail\n");
        for (int i = 0; i < MAX; i++) {
            csv.append("Nom;Prenom;eleve").append(i).append("@ecole.fr\n");
        }

        assertThat(lire(csv.toString()).lignes()).hasSize(MAX);
    }
}
