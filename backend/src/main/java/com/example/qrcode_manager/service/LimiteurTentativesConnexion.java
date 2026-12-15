package com.example.qrcode_manager.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponseException;

/**
 * Limite les essais de mot de passe : après {@value #MAX_ECHECS} échecs pour un même mail,
 * la connexion est refusée (429) jusqu'à la fin d'une fenêtre de 15 minutes ouverte au premier échec.
 * Une connexion réussie remet le compteur à zéro.
 *
 * <p>Limites assumées (ADR 0011) : compteur en mémoire, perdu au redémarrage et propre à une instance ;
 * quelques requêtes simultanées peuvent dépasser le seuil de peu. Un tiers peut aussi bloquer la
 * connexion d'un compte pendant 15 minutes en ratant exprès : c'est le prix de la protection
 * contre l'essai de mots de passe en série.
 */
@Component
public class LimiteurTentativesConnexion {

    static final int MAX_ECHECS = 5;
    static final Duration FENETRE = Duration.ofMinutes(15);
    /** Au-delà, les entrées expirées sont purgées, pour que la mémoire ne grossisse pas sans fin. */
    private static final int TAILLE_AVANT_PURGE = 10_000;

    private record Echecs(int nombre, Instant debut) {}

    private final Clock clock;
    private final ConcurrentHashMap<String, Echecs> echecsParMail = new ConcurrentHashMap<>();

    public LimiteurTentativesConnexion(Clock clock) {
        this.clock = clock;
    }

    /** Lève une erreur 429 si ce mail a épuisé ses essais dans la fenêtre en cours. */
    public void verifier(String mail) {
        Echecs echecs = echecsParMail.get(mail);
        if (echecs != null && !expire(echecs) && echecs.nombre() >= MAX_ECHECS) {
            ProblemDetail probleme = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
                "Trop de tentatives de connexion. Réessayez dans quelques minutes.");
            probleme.setTitle("Trop de tentatives");
            throw new ErrorResponseException(HttpStatus.TOO_MANY_REQUESTS, probleme, null);
        }
    }

    /** Enregistre un échec (mot de passe faux ou mail inconnu). */
    public void echec(String mail) {
        echecsParMail.compute(mail, (cle, echecs) -> echecs == null || expire(echecs)
            ? new Echecs(1, clock.instant())
            : new Echecs(echecs.nombre() + 1, echecs.debut()));
        if (echecsParMail.size() > TAILLE_AVANT_PURGE) {
            echecsParMail.values().removeIf(this::expire);
        }
    }

    /** Connexion réussie : on oublie les échecs précédents. */
    public void succes(String mail) {
        echecsParMail.remove(mail);
    }

    private boolean expire(Echecs echecs) {
        return !clock.instant().isBefore(echecs.debut().plus(FENETRE));
    }
}
