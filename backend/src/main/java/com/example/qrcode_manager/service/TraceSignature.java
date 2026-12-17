package com.example.qrcode_manager.service;

import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Tracé d'une signature : uniquement l'attribut {@code d} d'un chemin SVG (contrat : {@code TraceSignature}
 * dans models.ts). Jamais de SVG complet : il pourrait contenir du script, affiché ensuite chez le formateur.
 *
 * <p>Mêmes valeurs que {@code FORMAT_TRACE_SIGNATURE} et {@code TAILLE_MAX_SIGNATURE} du front : les
 * modifier des deux côtés à la fois.
 */
public final class TraceSignature {

    /** Longueur maximale, vérifiée avant l'expression régulière. */
    public static final int TAILLE_MAX = 20_000;

    /**
     * Grammaire du contrat ({@code ^M\d+(\.\d)? \d+(\.\d)?( [ML]\d+(\.\d)? \d+(\.\d)?)*$}), écrite avec des
     * groupes non capturants et un quantificateur possessif : même langage, mais sans retour arrière ni
     * récursion par répétition, qui feraient déborder la pile sur un tracé de 20 000 caractères.
     * Appliquée avec {@code matches()} : toute la chaîne doit correspondre, pas seulement un morceau.
     */
    static final Pattern FORMAT = Pattern.compile(
        "M\\d+(?:\\.\\d)? \\d+(?:\\.\\d)?(?: [ML]\\d+(?:\\.\\d)? \\d+(?:\\.\\d)?)*+");

    private TraceSignature() {}

    /** 400 si le tracé est vide, trop long ou hors grammaire ; sinon le renvoie tel quel. */
    public static String verifier(String trace) {
        if (trace == null || trace.isBlank()) {
            throw invalide("La signature est vide.");
        }
        if (trace.length() > TAILLE_MAX) {
            throw invalide("La signature est trop longue.");
        }
        if (!FORMAT.matcher(trace).matches()) {
            throw invalide("Format de signature invalide.");
        }
        return trace;
    }

    private static ResponseStatusException invalide(String detail) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, detail);
    }
}
