package com.example.qrcode_manager.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.qrcode_manager.dto.LoginRequest;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.repository.CompteRepository;
import com.example.qrcode_manager.repository.EleveRepository;
import com.example.qrcode_manager.testing.HorlogeReglable;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.ErrorResponseException;

/**
 * Règles anti-énumération de la connexion, sans mesurer de temps : on compte les vrais calculs
 * BCrypt. Chaque refus doit en faire exactement un, qu'il s'agisse d'un mail inconnu, d'un mot de
 * passe trop long ou d'un ancien mot de passe resté en clair ; sinon ces cas répondraient plus
 * vite qu'un mauvais mot de passe, et révéleraient quels comptes existent.
 */
class AuthServiceTest {

    /**
     * BCrypt réel qui compte ses <em>calculs</em> : seulement les comparaisons avec un haché BCrypt.
     * Avec un haché qui n'en est pas un (mot de passe en clair), BCrypt répond « faux » tout de suite,
     * sans calcul : ce n'est pas compté, comme en réalité ce n'est pas du temps passé.
     */
    private static final class EncodeurCompteur implements PasswordEncoder {
        private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(4); // rapide en test
        final AtomicInteger comparaisons = new AtomicInteger();

        @Override public String encode(CharSequence brut) { return bcrypt.encode(brut); }

        @Override public boolean matches(CharSequence brut, String hache) {
            if (hache != null && hache.startsWith("$2")) {
                comparaisons.incrementAndGet();
            }
            return bcrypt.matches(brut, hache);
        }
    }

    private static final String MAIL = "alice@ecole.fr";

    private CompteRepository comptes;
    private EncodeurCompteur encodeur;
    private AuthService service;

    @BeforeEach
    void preparer() {
        comptes = mock(CompteRepository.class);
        EleveRepository eleves = mock(EleveRepository.class);
        when(eleves.findFirstByCompte_Id(anyLong())).thenReturn(Optional.empty());
        JetonService jetons = mock(JetonService.class);
        when(jetons.emettre(any())).thenReturn("jeton");
        encodeur = new EncodeurCompteur();
        service = new AuthService(comptes, eleves, encodeur, jetons,
            new LimiteurTentativesConnexion(new HorlogeReglable()));
        when(comptes.findByMailIgnoreCase(anyString())).thenReturn(Optional.empty());
    }

    private Compte compte(String hache) {
        Compte compte = new Compte();
        compte.setId(1L);
        compte.setRole("PROF");
        compte.setMail(MAIL);
        compte.setPasswordHash(hache);
        when(comptes.findByMailIgnoreCase(MAIL)).thenReturn(Optional.of(compte));
        return compte;
    }

    private int comparaisonsPour(String mail, String motDePasse) {
        encodeur.comparaisons.set(0);
        assertThatThrownBy(() -> service.connecter(new LoginRequest(mail, motDePasse)))
            .isInstanceOfSatisfying(ErrorResponseException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(401));
        return encodeur.comparaisons.get();
    }

    @Test
    void unMauvaisMotDePasseFaitUnCalculBCrypt() {
        compte(encodeur.encode("le-bon-mot-de-passe"));

        assertThat(comparaisonsPour(MAIL, "mauvais")).isEqualTo(1);
    }

    @Test
    void unMailInconnuFaitAussiUnCalculBCrypt() {
        assertThat(comparaisonsPour("inconnu@ecole.fr", "mauvais")).isEqualTo(1);
    }

    @Test
    void unMotDePasseTropLongFaitAussiUnCalculBCrypt() {
        compte(encodeur.encode("le-bon-mot-de-passe"));

        assertThat(comparaisonsPour(MAIL, "é".repeat(40))).isEqualTo(1); // 80 octets
    }

    @Test
    void unAncienMotDePasseEnClairFaitAussiUnCalculBCryptEtEstRefuse() {
        compte("le-bon-mot-de-passe"); // stocké tel quel, comme avant l'ADR 0011

        assertThat(comparaisonsPour(MAIL, "le-bon-mot-de-passe")).isEqualTo(1);
    }

    @Test
    void connecteAvecLeBonMotDePasse() {
        compte(encodeur.encode("le-bon-mot-de-passe"));

        assertThat(service.connecter(new LoginRequest(MAIL, "le-bon-mot-de-passe")).token()).isEqualTo("jeton");
    }
}
