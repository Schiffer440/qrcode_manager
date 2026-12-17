package com.example.qrcode_manager.service;
import org.springframework.transaction.annotation.Transactional;
import com.example.qrcode_manager.dto.CompteCreateRequest;
import com.example.qrcode_manager.dto.CompteResponse;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.repository.CompteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.example.qrcode_manager.service.EmailService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Comptes de connexion. Les formateurs et les élèves sont créés par {@link ProfService} et
 * {@link EleveService}, qui passent par {@link #creer} et {@link #modifier} : les règles du mail
 * (unique sans tenir compte de la casse, enregistré en minuscules) et du mot de passe (haché par
 * BCrypt, jamais stocké en clair, ADR 0011) sont ainsi au même endroit.
 */
@Service
public class CompteService {
    private final CompteRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    public CompteService(
            CompteRepository repository,
            PasswordEncoder passwordEncoder,
            EmailService emailService
    ) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
    }

    public CompteResponse create(CompteCreateRequest request) {
        if (repository.existsByMailIgnoreCase(request.mail().trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette adresse mail existe déjà.");
        }
        // BCrypt n'utilise que 72 octets : au-delà, il lèverait une erreur (500). Les accents comptent double.
        if (request.motDePasse().getBytes(StandardCharsets.UTF_8).length > AuthService.TAILLE_MAX_MOT_DE_PASSE_OCTETS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le mot de passe est trop long.");
        }
        Compte compte = new Compte();
        compte.setRole(request.role().trim().toUpperCase(Locale.ROOT));
        compte.setNom(request.nom().trim());
        compte.setPrenom(request.prenom().trim());
        compte.setMail(request.mail().trim().toLowerCase(Locale.ROOT));
        // Le mot de passe arrive en clair (dans HTTPS) et n'est stocké que haché, par BCrypt (ADR 0011).
        compte.setPasswordHash(passwordEncoder.encode(request.motDePasse()));
        return toResponse(repository.save(compte));
    }

    public List<CompteResponse> findAll() {
        return repository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * Crée et enregistre un compte.
     *
     * @throws ResponseStatusException 409 si le mail est déjà pris, 400 si le mot de passe dépasse ce que BCrypt accepte
     */
    public Compte creer(String role, String nom, String prenom,
                        String mail, String motDePasse) {

        String mailNormalise = normaliserMail(mail);

        if (repository.existsByMailIgnoreCase(mailNormalise)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "MAIL_DEJA_UTILISE"
            );
        }

        Compte compte = new Compte();
        compte.setRole(role);
        compte.setNom(nom.trim());
        compte.setPrenom(prenom.trim());
        compte.setMail(mailNormalise);
        compte.setPasswordHash(hacher(motDePasse));

        // Enregistrement du compte en base de données
        Compte compteEnregistre = repository.save(compte);

        // Envoi de l'email de bienvenue
        try {
            emailService.sendWelcomeEmail(
                    compteEnregistre.getMail(),
                    compteEnregistre.getPrenom()
            );
        } catch (Exception e) {
            System.err.println(
                    "Erreur lors de l'envoi de l'email de bienvenue : "
                            + e.getMessage()
            );
        }

        return compteEnregistre;
    }

    /**
     * Modifie l'identité d'un compte. Le rôle ne change jamais.
     *
     * @param motDePasse nouveau mot de passe, ou null pour garder l'actuel
     * @throws ResponseStatusException 409 si le mail est pris par un autre compte, 400 si le mot de passe est trop long
     */
    @Transactional
    public void modifier(
            Compte compte,
            String nom,
            String prenom,
            String mail,
            String motDePasse
    ) {
        String mailNormalise = normaliserMail(mail);

        if (repository.existsByMailIgnoreCaseAndIdNot(
                mailNormalise, compte.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "MAIL_DEJA_UTILISE"
            );
        }

        compte.setNom(nom.trim());
        compte.setPrenom(prenom.trim());
        compte.setMail(mailNormalise);

        boolean motDePasseModifie =
                motDePasse != null && !motDePasse.isBlank();

        if (motDePasseModifie) {
            compte.setPasswordHash(hacher(motDePasse));
        }

        Compte compteEnregistre = repository.save(compte);

        if (motDePasseModifie) {
            try {
                emailService.sendPasswordResetEmail(
                        compteEnregistre.getMail(),
                        compteEnregistre.getPrenom()
                );
            } catch (Exception e) {
                System.err.println(
                        "Erreur lors de l'envoi de l'email : "
                                + e.getMessage()
                );
            }
        }
    }
    public Compte findById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Compte introuvable"
                ));
    }

    /** Vrai si le mail est déjà pris (sans tenir compte de la casse ni des espaces autour). */
    public boolean mailUtilise(String mail) {
        return repository.existsByMailIgnoreCase(normaliserMail(mail));
    }

    /** Mail tel qu'il est enregistré : sans espaces autour, en minuscules. */
    public static String normaliserMail(String mail) {
        return mail.trim().toLowerCase(Locale.ROOT);
    }

    /** Le mot de passe arrive en clair (dans HTTPS) et n'est stocké que haché, par BCrypt (ADR 0011). */
    private String hacher(String motDePasse) {
        // BCrypt n'utilise que 72 octets : au-delà, il lèverait une erreur (500). Les accents comptent double.
        if (motDePasse.getBytes(StandardCharsets.UTF_8).length > AuthService.TAILLE_MAX_MOT_DE_PASSE_OCTETS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le mot de passe est trop long.");
        }
        return passwordEncoder.encode(motDePasse);
    }

    private CompteResponse toResponse(Compte c) {
        return new CompteResponse(
                c.getId(),
                c.getRole(),
                c.getNom(),
                c.getPrenom(),
                c.getMail()
        );
    }
}
