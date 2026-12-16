package com.example.qrcode_manager.service;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lit le fichier CSV d'un import d'élèves, sans rien vérifier en base (voir {@link ImportElevesService}).
 *
 * <p>Format accepté, pensé pour un export de tableur fait par une personne non technicienne :
 * <ul>
 *   <li>une ligne d'en-tête avec les colonnes {@code nom}, {@code prenom} et {@code mail}, dans n'importe
 *       quel ordre, sans tenir compte de la casse ni des accents ({@code Prénom}, {@code E-mail} conviennent) ;
 *       les autres colonnes sont ignorées ;</li>
 *   <li>séparateur point-virgule (export Excel en français) ou virgule, déduit de l'en-tête ;</li>
 *   <li>encodage UTF-8 (avec ou sans BOM), sinon Windows-1252 (export « CSV » d'Excel sous Windows) ;</li>
 *   <li>champs éventuellement entre guillemets, {@code ""} pour un guillemet ; les lignes vides sont ignorées.</li>
 * </ul>
 * Les numéros de ligne des erreurs sont ceux du fichier (l'en-tête est la ligne 1), pour que
 * l'administration retrouve la ligne dans son tableur.
 */
public final class LecteurCsvEleves {

    /** Une ligne d'élève lue, champs sans espaces autour (pas encore validés). */
    public record LigneEleve(int ligne, String nom, String prenom, String mail) {}

    /** Erreur rattachée à une ligne du fichier (contrat : {@code ErreurLigneImport}). */
    public record ErreurLigne(int ligne, String message) {}

    /** Lignes lues, ou erreurs de format (alors aucune ligne n'est à importer). */
    public record Resultat(List<LigneEleve> lignes, List<ErreurLigne> erreurs) {}

    static final String ENTETE_ATTENDUE = "La première ligne doit donner les colonnes nom, prenom et mail.";

    /**
     * Au-delà, la lecture s'arrête : un fichier piégé de 256 Ko de guillemets produirait sinon plus de
     * cent mille erreurs, soit une réponse de plusieurs Mo.
     */
    static final int MAX_ERREURS = 50;

    private static final Map<String, String> COLONNES = Map.of(
        "nom", "nom",
        "prenom", "prenom",
        "mail", "mail",
        "email", "mail",
        "courriel", "mail",
        "adressemail", "mail");

    private LecteurCsvEleves() {}

    /**
     * @param maxEleves au-delà de ce nombre de lignes d'élèves, le fichier est refusé en entier
     */
    public static Resultat lire(byte[] contenu, int maxEleves) {
        List<String> lignes = decouperEnLignes(decoder(contenu));

        int indexEntete = 0;
        while (indexEntete < lignes.size() && lignes.get(indexEntete).isBlank()) {
            indexEntete++;
        }
        if (indexEntete == lignes.size()) {
            return erreur(1, "Le fichier est vide.");
        }
        String entete = lignes.get(indexEntete);
        char separateur = entete.indexOf(';') >= 0 ? ';' : ',';
        Map<String, Integer> positions = positionsDesColonnes(entete, separateur);
        if (positions == null) {
            return erreur(indexEntete + 1, ENTETE_ATTENDUE);
        }

        List<LigneEleve> eleves = new ArrayList<>();
        List<ErreurLigne> erreurs = new ArrayList<>();
        for (int i = indexEntete + 1; i < lignes.size(); i++) {
            int numero = i + 1;
            List<String> champs = champs(lignes.get(i), separateur);
            if (champs == null) {
                erreurs.add(new ErreurLigne(numero, "Guillemet non refermé."));
                if (erreurs.size() == MAX_ERREURS) {
                    erreurs.add(new ErreurLigne(numero, "Trop d'erreurs : lecture arrêtée à cette ligne."));
                    break;
                }
                continue;
            }
            if (champs.stream().allMatch(String::isBlank)) {
                continue;
            }
            if (eleves.size() + erreurs.size() == maxEleves) {
                return erreur(numero, "Le fichier contient plus de " + maxEleves + " élèves : découpez-le en plusieurs fichiers.");
            }
            eleves.add(new LigneEleve(numero,
                champ(champs, positions.get("nom")),
                champ(champs, positions.get("prenom")),
                champ(champs, positions.get("mail"))));
        }
        if (!erreurs.isEmpty()) {
            return new Resultat(List.of(), erreurs);
        }
        if (eleves.isEmpty()) {
            return erreur(indexEntete + 1, "Le fichier ne contient aucun élève après la ligne d'en-tête.");
        }
        return new Resultat(eleves, List.of());
    }

    private static Resultat erreur(int ligne, String message) {
        return new Resultat(List.of(), List.of(new ErreurLigne(ligne, message)));
    }

    /** UTF-8 strict (BOM retiré), sinon Windows-1252 : un « é » d'Excel Windows ne doit pas devenir « � ». */
    static String decoder(byte[] contenu) {
        try {
            String texte = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(contenu))
                .toString();
            return texte.startsWith("﻿") ? texte.substring(1) : texte;
        } catch (CharacterCodingException pasUtf8) {
            return new String(contenu, Charset.forName("windows-1252"));
        }
    }

    private static List<String> decouperEnLignes(String texte) {
        return List.of(texte.split("\r\n|\r|\n", -1));
    }

    /** Position de chaque colonne utile, ou null s'il en manque une (ou si l'une est en double). */
    private static Map<String, Integer> positionsDesColonnes(String entete, char separateur) {
        List<String> titres = champs(entete, separateur);
        if (titres == null) {
            return null;
        }
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < titres.size(); i++) {
            String colonne = COLONNES.get(normaliserTitre(titres.get(i)));
            if (colonne != null && positions.putIfAbsent(colonne, i) != null) {
                return null;
            }
        }
        return positions.keySet().equals(Set.of("nom", "prenom", "mail")) ? positions : null;
    }

    /** « Prénom », « E-mail », « adresse mail » → « prenom », « email », « adressemail ». */
    private static String normaliserTitre(String titre) {
        String sansAccents = Normalizer.normalize(titre, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sansAccents.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }

    private static String champ(List<String> champs, int position) {
        return position < champs.size() ? champs.get(position).strip() : "";
    }

    /** Découpe une ligne en champs ; null si un guillemet n'est pas refermé. */
    static List<String> champs(String ligne, char separateur) {
        List<String> champs = new ArrayList<>();
        StringBuilder courant = new StringBuilder();
        boolean entreGuillemets = false;
        for (int i = 0; i < ligne.length(); i++) {
            char c = ligne.charAt(i);
            if (entreGuillemets) {
                if (c == '"' && i + 1 < ligne.length() && ligne.charAt(i + 1) == '"') {
                    courant.append('"');
                    i++;
                } else if (c == '"') {
                    entreGuillemets = false;
                } else {
                    courant.append(c);
                }
            } else if (c == '"' && courant.toString().isBlank()) {
                courant.setLength(0);
                entreGuillemets = true;
            } else if (c == separateur) {
                champs.add(courant.toString());
                courant.setLength(0);
            } else {
                courant.append(c);
            }
        }
        if (entreGuillemets) {
            return null;
        }
        champs.add(courant.toString());
        return champs;
    }
}
