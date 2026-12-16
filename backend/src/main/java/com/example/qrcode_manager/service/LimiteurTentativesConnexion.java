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
 * Limite les essais de connexion : {@value #MAX_TENTATIVES} tentatives par compte dans une fenêtre
 * de 15 minutes ouverte à la première ; au-delà, refus (429) jusqu'à la fin de la fenêtre.
 * Une connexion réussie remet le compteur à zéro.
 *
 * <p>Ce sont les <em>tentatives</em> qui sont comptées, avant la vérification du mot de passe, en une
 * seule opération atomique : des requêtes envoyées en même temps ne peuvent pas toutes passer le
 * contrôle pendant que BCrypt calcule (relecture de sécurité de l'ADR 0011).
 *
 * <p>Limites assumées : compteur en mémoire, perdu au redémarrage et propre à une instance. Un tiers
 * peut bloquer la connexion d'un compte pendant 15 minutes en ratant exprès : c'est le prix de la
 * protection contre l'essai de mots de passe en série. Pas de limite par adresse IP.
 */
@Component
public class LimiteurTentativesConnexion {

    public static final int MAX_TENTATIVES = 5;
    public static final Duration FENETRE = Duration.ofMinutes(15);
    /** Au-delà, les entrées expirées sont purgées, pour que la mémoire ne grossisse pas sans fin. */
    private static final int TAILLE_AVANT_PURGE = 10_000;

    private record Tentatives(int nombre, Instant debut) {}

    private final Clock clock;
    private final ConcurrentHashMap<String, Tentatives> tentativesParCle = new ConcurrentHashMap<>();

    public LimiteurTentativesConnexion(Clock clock) {
        this.clock = clock;
    }

    /**
     * Enregistre une tentative pour cette clé, et lève une erreur 429 si elle dépasse le maximum
     * de la fenêtre en cours. À appeler AVANT de vérifier le mot de passe.
     *
     * @param cle identifiant stable du compte visé (son id s'il existe, sinon le mail saisi normalisé)
     */
    public void tenter(String cle) {
        Tentatives tentatives = tentativesParCle.compute(cle, (k, precedentes) ->
            precedentes == null || expire(precedentes)
                ? new Tentatives(1, clock.instant())
                : new Tentatives(precedentes.nombre() + 1, precedentes.debut()));
        if (tentativesParCle.size() > TAILLE_AVANT_PURGE) {
            tentativesParCle.values().removeIf(this::expire);
        }
        if (tentatives.nombre() > MAX_TENTATIVES) {
            ProblemDetail probleme = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
                "Trop de tentatives de connexion. Réessayez dans quelques minutes.");
            probleme.setTitle("Trop de tentatives");
            throw new ErrorResponseException(HttpStatus.TOO_MANY_REQUESTS, probleme, null);
        }
    }

    /** Connexion réussie : on oublie les tentatives précédentes. */
    public void succes(String cle) {
        tentativesParCle.remove(cle);
    }

    private boolean expire(Tentatives tentatives) {
        return !clock.instant().isBefore(tentatives.debut().plus(FENETRE));
    }
}
