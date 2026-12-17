package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.CompteConnecteResponse;
import com.example.qrcode_manager.dto.LoginRequest;
import com.example.qrcode_manager.dto.LoginResponse;
import com.example.qrcode_manager.dto.PromotionResponse;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.repository.CompteRepository;
import com.example.qrcode_manager.repository.EleveRepository;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Connexion et compte connecté (ADR 0011).
 *
 * <p>Les erreurs sont des {@link ErrorResponseException} : Spring les rend au format problem details
 * (RFC 9457), celui du contrat d'API, que le front lit ({@code detail}, puis {@code title}).
 */
@Service
public class AuthService {

    /** BCrypt n'utilise que les 72 premiers octets : au-delà, le mot de passe est refusé. */
    public static final int TAILLE_MAX_MOT_DE_PASSE_OCTETS = com.example.qrcode_manager.dto.LimitesSaisie.TAILLE_MAX_MOT_DE_PASSE_OCTETS;

    private final CompteRepository comptes;
    private final EleveRepository eleves;
    private final PasswordEncoder passwordEncoder;
    private final JetonService jetons;
    private final LimiteurTentativesConnexion limiteur;

    /**
     * Haché d'un mot de passe que personne ne connaît, comparé quand le mail est inconnu :
     * la réponse prend alors le même temps que pour un mauvais mot de passe, et ne révèle pas
     * quels mails ont un compte.
     */
    private final String hacheFactice;

    public AuthService(CompteRepository comptes, EleveRepository eleves, PasswordEncoder passwordEncoder,
            JetonService jetons, LimiteurTentativesConnexion limiteur) {
        this.comptes = comptes;
        this.eleves = eleves;
        this.passwordEncoder = passwordEncoder;
        this.jetons = jetons;
        this.limiteur = limiteur;
        this.hacheFactice = passwordEncoder.encode("compte-inexistant-" + System.nanoTime());
    }

    /**
     * Vérifie le mail et le mot de passe, puis émet un jeton.
     * Même erreur 401 pour un mail inconnu et un mauvais mot de passe ; 429 après trop d'échecs.
     */
    @Transactional(readOnly = true)
    public LoginResponse connecter(LoginRequest requete) {
        String mail = requete.mail().trim().toLowerCase(Locale.ROOT);
        Optional<Compte> compte = comptes.findByMailIgnoreCase(mail);

        // Clé du limiteur : l'id du compte trouvé. PostgreSQL retrouve le même compte pour des
        // variantes du mail (casse, « ı » pour « i »…) que Java ne normalise pas pareil ; avec le mail
        // saisi comme clé, chaque variante aurait eu ses propres essais. Mail inconnu : la saisie.
        String cle = compte.map(c -> "compte:" + c.getId()).orElse("mail:" + mail);
        limiteur.tenter(cle);

        boolean motDePasseValide = motDePasseCorrespond(requete.motDePasse(),
            compte.map(Compte::getPasswordHash).orElse(hacheFactice));
        if (compte.isEmpty() || !motDePasseValide) {
            throw erreur(HttpStatus.UNAUTHORIZED, "Identifiants invalides", "Mail ou mot de passe incorrect");
        }
        limiteur.succes(cle);
        return new LoginResponse(jetons.emettre(compte.get()), versReponse(compte.get()));
    }

    /**
     * Compte du porteur du jeton, relu en base : un compte supprimé depuis l'émission du jeton
     * n'a plus accès à rien (401).
     */
    @Transactional(readOnly = true)
    public CompteConnecteResponse compteConnecte(String idCompte) {
        return parseId(idCompte)
            .flatMap(comptes::findById)
            .map(this::versReponse)
            .orElseThrow(() -> erreur(HttpStatus.UNAUTHORIZED, "Non connecté", "Ce compte n'existe plus"));
    }

    /**
     * Compare sans jamais lever d'exception, et toujours avec un vrai calcul BCrypt : un mot de passe
     * trop long pour BCrypt, ou un haché stocké qui n'est pas au format BCrypt (ancien mot de passe
     * en clair), donne « faux » après une comparaison avec le haché factice. Sans elle, ces comptes
     * répondraient beaucoup plus vite qu'un mail inconnu, ce qui révélerait qu'ils existent.
     */
    private boolean motDePasseCorrespond(String saisi, String hache) {
        boolean tropLong = saisi.getBytes(StandardCharsets.UTF_8).length > TAILLE_MAX_MOT_DE_PASSE_OCTETS;
        if (tropLong || hache == null || !hache.startsWith("$2")) {
            passwordEncoder.matches(tropLong ? "" : saisi, hacheFactice);
            return false;
        }
        try {
            return passwordEncoder.matches(saisi, hache);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private CompteConnecteResponse versReponse(Compte compte) {
        PromotionResponse promotion = eleves.findFirstByCompte_Id(compte.getId())
            .map(eleve -> new PromotionResponse(eleve.getPromotion().getId(), eleve.getPromotion().getNom()))
            .orElse(null);
        return new CompteConnecteResponse(compte.getId(), compte.getRole(), compte.getNom(),
            compte.getPrenom(), compte.getMail(), promotion);
    }

    private static Optional<Long> parseId(String id) {
        try {
            return Optional.of(Long.valueOf(id));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static ErrorResponseException erreur(HttpStatus statut, String titre, String detail) {
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(statut, detail);
        probleme.setTitle(titre);
        return new ErrorResponseException(statut, probleme, null);
    }
}
