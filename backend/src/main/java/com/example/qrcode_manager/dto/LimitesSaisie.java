package com.example.qrcode_manager.dto;

/**
 * Limites des champs saisis dans l'administration. Les mêmes valeurs sont dans le contrat
 * (frontend/src/app/core/api/models.ts) : les modifier des deux côtés à la fois.
 */
public final class LimitesSaisie {
    /** Nom ou prénom d'une personne. */
    public static final int TAILLE_MAX_NOM = 100;
    /** Longueur maximale d'une adresse mail (RFC 5321). */
    public static final int TAILLE_MAX_MAIL = 254;
    public static final int TAILLE_MIN_MOT_DE_PASSE = 8;
    public static final int TAILLE_MAX_MOT_DE_PASSE = 100;
    public static final int TAILLE_MAX_NOM_PROMOTION = 100;
    public static final int NUMERO_SALLE_MAX = 99_999;
    /** Nom d'un cours (colonne cours.nom_cours). */
    public static final int TAILLE_MAX_NOM_COURS = 200;
    /** Fichier d'import CSV : même valeur que spring.servlet.multipart.max-file-size. */
    public static final int TAILLE_MAX_FICHIER_IMPORT_OCTETS = 256 * 1024;
    /** BCrypt n'utilise que 72 octets (UTF-8 : un accent en compte deux) ; au-delà, mot de passe refusé. */
    public static final int TAILLE_MAX_MOT_DE_PASSE_OCTETS = 72;

    private LimitesSaisie() {}
}
