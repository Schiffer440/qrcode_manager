package com.example.qrcode_manager.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Jetons du QR code de signature (ADR 0016), calculés et vérifiés sans écriture en base.
 *
 * <ul>
 *   <li><b>Jeton du QR</b> : affiché sur l'ordinateur de l'élève, il change toutes les {@link #FENETRE}.
 *       Format {@code idCours.idCompte.fenêtre.mac}. Le jeton de la fenêtre précédente reste accepté
 *       (latence, temps de visée) : un jeton vit donc entre 10 et 20 s.</li>
 *   <li><b>Laissez-passer</b> : remis au téléphone qui scanne un jeton valable, il dure {@link #DUREE_PASSE}
 *       pour laisser le temps de se connecter. Format {@code idCours.idCompte.expiration.mac}.</li>
 * </ul>
 *
 * <p>Le MAC est un HMAC-SHA256 calculé avec une clé dérivée de JWT_SECRET (jamais la clé des JWT elle-même),
 * sur le type du jeton suivi de son contenu : un laissez-passer ne peut pas servir de jeton de QR, ni
 * l'inverse. Les identifiants sont en clair : ils ne donnent aucun droit, l'élève doit toujours se connecter
 * et le back vérifie que le laissez-passer est le sien.
 */
@Component
public class JetonsQrSignature {

    /** Durée d'affichage d'un QR code avant son remplacement. */
    public static final Duration FENETRE = Duration.ofSeconds(10);
    /** Temps laissé au téléphone, après le scan, pour se connecter et arriver sur la page de signature. */
    public static final Duration DUREE_PASSE = Duration.ofMinutes(5);

    /** Libellé de dérivation de la clé : la changer invalide tous les jetons et laissez-passer en cours. */
    private static final String LIBELLE_CLE = "emargement/qr-signature/v1";
    private static final String TYPE_JETON = "jeton";
    private static final String TYPE_PASSE = "passe";
    /** Trois entiers positifs, puis le MAC en base64url sans remplissage (32 octets → 43 caractères). */
    private static final Pattern FORMAT = Pattern.compile("(\\d{1,18})\\.(\\d{1,18})\\.(\\d{1,18})\\.([A-Za-z0-9_-]{43})");
    /** Borne vérifiée avant l'expression régulière : une chaîne énorme est refusée sans être parcourue. */
    private static final int TAILLE_MAX = 120;

    private final SecretKey cle;
    private final Clock clock;

    public JetonsQrSignature(SecretKey cleJwt, Clock clock) {
        this.cle = deriver(cleJwt);
        this.clock = clock;
    }

    /** Jeton du QR et fin de sa fenêtre d'affichage. */
    public record Jeton(String valeur, Instant expireLe) {}

    /** Laissez-passer remis au téléphone après un scan valable. */
    public record Passe(long coursId, long compteId, String valeur, Instant expireLe) {}

    /** Jeton de la fenêtre en cours pour cet élève et ce cours. */
    public Jeton jeton(long coursId, long compteId) {
        long fenetre = fenetre(clock.instant());
        String contenu = coursId + "." + compteId + "." + fenetre;
        return new Jeton(contenu + "." + mac(TYPE_JETON, contenu),
            Instant.ofEpochSecond((fenetre + 1) * FENETRE.toSeconds()));
    }

    /**
     * Échange un jeton de QR contre un laissez-passer, si le jeton est authentique et de la fenêtre en cours
     * ou de la précédente. Vide sinon (falsifié, mal formé, expiré, ou daté du futur).
     */
    public Optional<Passe> echanger(String jeton) {
        return lire(TYPE_JETON, jeton).flatMap(champs -> {
            long fenetreCourante = fenetre(clock.instant());
            long fenetre = champs[2];
            if (fenetre != fenetreCourante && fenetre != fenetreCourante - 1) {
                return Optional.empty();
            }
            long expiration = clock.instant().plus(DUREE_PASSE).getEpochSecond();
            String contenu = champs[0] + "." + champs[1] + "." + expiration;
            return Optional.of(new Passe(champs[0], champs[1], contenu + "." + mac(TYPE_PASSE, contenu),
                Instant.ofEpochSecond(expiration)));
        });
    }

    /** Laissez-passer authentique et pas encore expiré ; vide sinon. */
    public Optional<Passe> lirePasse(String passe) {
        return lire(TYPE_PASSE, passe)
            .filter(champs -> clock.instant().getEpochSecond() < champs[2])
            .map(champs -> new Passe(champs[0], champs[1], passe, Instant.ofEpochSecond(champs[2])));
    }

    // ------------------------------------------------------------------ outils

    /** Les trois nombres d'un jeton dont le MAC est correct pour ce type ; vide sinon. */
    private Optional<long[]> lire(String type, String valeur) {
        if (valeur == null || valeur.length() > TAILLE_MAX) {
            return Optional.empty();
        }
        Matcher m = FORMAT.matcher(valeur);
        if (!m.matches()) {
            return Optional.empty();
        }
        String contenu = m.group(1) + "." + m.group(2) + "." + m.group(3);
        // Comparaison en temps constant : le temps de réponse ne dit rien du MAC attendu.
        boolean authentique = MessageDigest.isEqual(
            mac(type, contenu).getBytes(StandardCharsets.US_ASCII),
            m.group(4).getBytes(StandardCharsets.US_ASCII));
        if (!authentique) {
            return Optional.empty();
        }
        return Optional.of(new long[] {
            Long.parseLong(m.group(1)), Long.parseLong(m.group(2)), Long.parseLong(m.group(3)) });
    }

    private static long fenetre(Instant instant) {
        return Math.floorDiv(instant.getEpochSecond(), FENETRE.toSeconds());
    }

    private String mac(String type, String contenu) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hmac(cle, type + ":" + contenu));
    }

    /** Clé propre aux QR codes : HMAC(JWT_SECRET, libellé). Une fuite de l'une ne donne pas l'autre. */
    static SecretKey deriver(SecretKey cleJwt) {
        return new SecretKeySpec(hmac(cleJwt, LIBELLE_CLE), "HmacSHA256");
    }

    private static byte[] hmac(SecretKey cle, String message) {
        try {
            // Une instance par appel : Mac n'est pas thread-safe.
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(cle);
            return mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 indisponible", e);
        }
    }
}
